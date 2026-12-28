package org.scalatest.mill.workers

import mill.api.TaskCtx
import org.scalatest.consolidation.{ModuleName, RunEvent}
import org.scalatest.consolidation.testresults.state.{ConsolidatedTestResultStateBuilder, ModuleResultState, ModuleResultStateBuilder, RunResultStateBuilder}
import org.scalatest.events.TestClassName
import org.scalatest.mill.arguments.{HaltOnFailure, RunArguments}
import org.scalatest.mill.evaluation.ThrownException
import org.scalatest.mill.eventlog.EventLogReader
import org.scalatest.mill.modules.moduleNamed
import org.scalatest.mill.output.RunnerOutputCapture

import java.nio.charset.Charset
import java.util.concurrent.LinkedBlockingQueue
import scala.util.{Failure, Success, Try}
import scala.util.control.NonFatal

/**
 * Run one test module's tests in forked JVMs.
 *
 * @param consolidation      receives the module's results
 * @param workerProvider     returns the provider of the workers for a plan
 * @param runArguments       the ScalaTest arguments of the module's runs
 * @param workerCharset      the charset of the workers' output
 * @param eventLogReader     returns the reader of an event log file. After the file exists, the reader calls the first
 *                           function to add a run, and calls the second function to add each event to that run.
 * @param awaitExit          calls the function that it receives, which waits for the next worker to exit and returns that
 *                           worker
 * @param haltOnFirstFailure halts `scalatest/test` if the module fails. `RunnableModule.testRun` describes what then happens
 *                           to the module and its workers.
 */
private[mill] final class JvmTestModuleRunner(
  moduleName:         ModuleName,
  consolidation:      ConsolidatedTestResultStateBuilder,
  workPlanner:        WorkPlanner,
  workerProvider:     WorkPlan => WorkerProvider,
  runArguments:       RunArguments,
  workerCharset:      Charset,
  eventLogReader:     (os.Path, () => RunResultStateBuilder, (RunResultStateBuilder, RunEvent) => Unit) => EventLogReader,
  awaitExit:          (() => ScalaTestWorker) => ScalaTestWorker,
  haltOnFirstFailure: HaltOnFirstFailure,
) {

  private val module: ModuleResultStateBuilder = consolidation.module(moduleName)

  def run(): Unit = {
    val wasHaltedBeforeStart =
      try {
        haltOnFirstFailure.hasHalted || planAndRunTests()
      } catch {
        case NonFatal(thrown) =>
          module.addFailure(ThrownException.errorOf(thrown))
          false
        case fatal: Throwable =>
          endWithFatalError(ThrownException.errorOf(fatal))
          throw fatal
      }
    if (wasHaltedBeforeStart && !hasFailed) module.endAsNotRun() else module.end()
    haltIfFailed()
  }

  // A fatal error must not halt `scalatest/test`. The lock stops `addEvent` from finding this failure and halting for it.
  private def endWithFatalError(message: String): Unit =
    synchronized {
      module.addFailure(message)
      module.end()
    }

  /** Returns true if it did not start a worker because `scalatest/test` had already halted. */
  private def planAndRunTests(): Boolean =
    workPlanner.plan(module) match {
      case Left(failure) =>
        module.addFailure(failure.moduleMessage)
        false
      case Right(plan) if plan.isEmpty =>
        requireTestResult()
        false
      case Right(plan) =>
        val provider = workerProvider(plan)
        val workers = plan.forkGroups.flatMap(workersFor(provider, _))
        val wasHaltedBeforeStart = haltOnFirstFailure.hasHalted
        if (!wasHaltedBeforeStart) {
          module.start()
          runWorkers(workers)
          if (haltOnFirstFailure.hasHalted) recordTestClassesNotRun(plan, workers)
          requireTestResult()
        }
        wasHaltedBeforeStart
    }

  private def runWorkers(workers: Seq[WorkerLauncher]): Unit = {
    val exited = new LinkedBlockingQueue[ScalaTestWorker]
    var remainingWorkers = workers.size
    workers.foreach { launcher =>
      val worker = start(launcher)
      worker.onExit(() => exited.add(worker))
      // A worker that ran on this thread has already exited. Halt if it failed, before the next worker starts.
      while (!exited.isEmpty) {
        recordEnd(exited.poll())
        remainingWorkers -= 1
      }
    }
    while (remainingWorkers > 0) {
      recordEnd(awaitExit(() => exited.take()))
      remainingWorkers -= 1
    }
  }

  private def recordEnd(worker: ScalaTestWorker): Unit = {
    worker.recordEnd()
    haltIfFailed()
  }

  private def workersFor(provider: WorkerProvider, work: ForkGroupWork): Seq[WorkerLauncher] =
    Try(provider.workersFor(work)) match {
      case Success(workers) =>
        workers
      case Failure(thrown) =>
        module.addFailure(s"Could not write the files of ${work.forkGroup.description}: $thrown")
        // Do not wait until the module ends to halt, because the workers of the other fork groups would start.
        haltOnFirstFailure.halt()
        Nil
    }

  private def start(launcher: WorkerLauncher): ScalaTestWorker = {
    val eventLogFile = launcher.directory / JvmTestModuleRunner.eventLogFileName
    val output = new RunnerOutputCapture(workerCharset)
    def addRun(): RunResultStateBuilder = {
      val run = module.addRun(Some(launcher.worker))
      output.addTo(run)
      run
    }
    val reader = eventLogReader(eventLogFile, addRun, addEvent)
    ScalaTestWorker.start(module, launcher.worker, reader, output, canStart = () => !haltOnFirstFailure.hasHalted) { requestStart =>
      launcher.launch(eventLogFile, output, requestStart)
    }
  }

  /** Called on the thread of the event log reader. */
  private def addEvent(run: RunResultStateBuilder, event: RunEvent): Unit = {
    val isFirstFailure = synchronized {
      run.add(event)
      event.canFailNode && shouldHalt
    }
    if (isFirstFailure) haltOnFirstFailure.halt()
  }

  private def haltIfFailed(): Unit = if (shouldHalt) haltOnFirstFailure.halt()

  // Reading the module's state is slow, so `hasFailed` is called only if a failure would halt `scalatest/test`.
  private def shouldHalt: Boolean = haltOnFirstFailure.shouldHaltOnNextFailure && hasFailed

  /**
   * Records the test classes that did not run because `scalatest/test` halted. `RunnableModule.testRun` says which test
   * classes these are. Every worker must have ended.
   *
   * Every other test class ran, or did not run for another reason, such as the death of its worker. The consolidation
   * shows that death as a failure of the worker, but it might not show the test class.
   *
   * If a worker dies just after it takes a test class, [[WorkerClaims.testClassesTaken]] might not contain the class. The
   * class is then recorded as not run by mistake.
   */
  private def recordTestClassesNotRun(plan: WorkPlan, workers: Seq[WorkerLauncher]): Unit =
    Try(workers.flatMap(testClassesThatMayHaveStarted)) match {
      case Success(mayHaveStarted) =>
        module.addTestClassesNotRun(plan.forkGroups.flatMap(_.testClasses).toSet -- mayHaveStarted)
      case Failure(thrown) =>
        module.addFailure(s"Could not find out which test classes did not run: $thrown")
    }

  private def testClassesThatMayHaveStarted(launcher: WorkerLauncher): Set[TestClassName] = {
    val run = moduleResultState.flatMap(_.runs.find(_.worker.contains(launcher.worker)))
    launcher.testClassesTaken -- run.toSeq.flatMap(_.testClassesNotRun)
  }

  private def moduleResultState: Option[ModuleResultState] = consolidation.state.moduleNamed(moduleName)

  private def hasFailed: Boolean = moduleResultState.exists(_.failed)

  // If a test class did not run, the module can have tests that it did not report.
  private def requireTestResult(): Unit =
    if (moduleResultState.exists(state => !state.failed && !state.hasTestResult && state.testClassesNotRun.isEmpty)) {
      if (runArguments.mustReturnTests)
        module.addFailure(noTestResultMessage)
      else
        module.noTestsMatched()
    }

  private def noTestResultMessage: String =
    if (runArguments.moduleTestAndSuiteFilterArgs.isEmpty) "no tests returned"
    else s"testArgsDefault ${runArguments.moduleTestAndSuiteFilterArgs.mkString(" ")} returned no tests"
}

private[mill] object JvmTestModuleRunner {

  // Mill does not write a file of this name in a worker's `processFolder`.
  val eventLogFileName: String = "scalatest-event-log.jsonl"

  /**
   * @param moduleName            the module's name
   * @param consolidation         receives the module's results
   * @param inputs                the module's settings
   * @param runArguments          the ScalaTest arguments of the module's runs
   * @param filesystemIgnoresCase if true, two folder names that differ only in case name the same folder
   * @param haltOnFirstFailure    halts `scalatest/test` if the module fails
   * @param taskCtx               the context of the task that runs the module's tests
   */
  def from(
    moduleName:            ModuleName,
    consolidation:         ConsolidatedTestResultStateBuilder,
    inputs:                JvmTestModuleInputs,
    runArguments:          RunArguments,
    moduleDirectory:       os.Path,
    filesystemIgnoresCase: Boolean,
    haltOnFailure:         HaltOnFailure,
    haltOnFirstFailure:    HaltOnFirstFailure,
    taskCtx:               TaskCtx,
  ): JvmTestModuleRunner = {
    val ctx = new ModuleDirectoryTaskCtx(taskCtx, moduleDirectory)
    val arguments = runArguments.commandLine
    new JvmTestModuleRunner(
      moduleName = moduleName,
      consolidation = consolidation,
      workPlanner = new WorkPlanner.Impl(
        testForkGrouping = inputs.testForkGroups,
        suiteMatchers = runArguments.suiteMatchers,
        // Mill does not run test discovery for batches.
        testDiscovery = Option.unless(inputs.testBatchFrameworkTasks)(new TestDiscovery.Impl(inputs, arguments, ctx)),
        filesystemIgnoresCase = filesystemIgnoresCase,
      ),
      workerProvider = plan =>
        if (inputs.testBatchFrameworkTasks)
          new WorkerProvider.Batch(plan, inputs, arguments, haltOnFailure, moduleDirectory, ctx)
        else
          new WorkerProvider.Queue(plan, inputs, arguments, haltOnFailure, moduleDirectory, ctx),
      runArguments = runArguments,
      workerCharset = RunnerOutputCapture.nativeCharset(sys.props.get),
      eventLogReader = EventLogReader.from,
      awaitExit = awaitNextExit => ctx.fork.blocking(awaitNextExit()),
      haltOnFirstFailure = haltOnFirstFailure,
    )
  }
}
