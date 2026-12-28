package org.scalatest.mill.workers

import mill.api.TaskCtx
import org.scalatest.consolidation.ModuleName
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
 * @param moduleName     the module's name
 * @param consolidation  the consolidation that takes the module's results
 * @param workPlanner    plan the module's work
 * @param workerProvider give the provider of the workers for a plan
 * @param runArguments   the ScalaTest arguments of the module's runs
 * @param workerCharset  the charset of the workers' output
 * @param eventLogReader give the reader of an event log file, which adds a run once the file exists
 * @param awaitExit      call the function it is given, which waits for the next worker to exit and gives that worker
 * @param hasHalted      whether `scalatest/test` has halted. `RunnableModule.testRun` states what then happens to the
 *                       module and to its workers.
 */
private[mill] final class JvmTestModuleRunner(
  moduleName:     ModuleName,
  consolidation:  ConsolidatedTestResultStateBuilder,
  workPlanner:    WorkPlanner,
  workerProvider: WorkPlan => WorkerProvider,
  runArguments:   RunArguments,
  workerCharset:  Charset,
  eventLogReader: (os.Path, () => RunResultStateBuilder) => EventLogReader,
  awaitExit:      (() => ScalaTestWorker) => ScalaTestWorker,
  hasHalted:      () => Boolean,
) {

  private val module: ModuleResultStateBuilder = consolidation.module(moduleName)

  def run(): Unit = {
    val haltedFirst =
      try {
        hasHalted() || planAndRunTests()
      } catch {
        case NonFatal(thrown) =>
          module.addFailure(ThrownException.errorOf(thrown))
          false
        case fatal: Throwable =>
          module.endedByFatalError(ThrownException.errorOf(fatal))
          throw fatal
      }
    if (haltedFirst && !hasFailed) module.endAsNotRun() else module.end()
  }

  /** Plan the module's work and run its tests. Give whether it started no worker because `scalatest/test` had halted. */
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
        val haltedFirst = hasHalted()
        if (!haltedFirst) {
          module.start()
          runToEnd(workers)
          if (hasHalted()) recordTestClassesNotRun(plan, workers)
          requireTestResult()
        }
        haltedFirst
    }

  private def runToEnd(workers: Seq[WorkerLauncher]): Unit = {
    val exited = new LinkedBlockingQueue[ScalaTestWorker]
    var endsToRecord = workers.size
    workers.foreach { launcher =>
      val worker = start(launcher)
      worker.onExit(() => exited.add(worker))
      // A worker that ran on this thread has already exited, and its failure must be known before the next one starts.
      while (!exited.isEmpty) {
        exited.poll().recordEnd()
        endsToRecord -= 1
      }
    }
    while (endsToRecord > 0) {
      awaitExit(() => exited.take()).recordEnd()
      endsToRecord -= 1
    }
  }

  private def workersFor(provider: WorkerProvider, work: ForkGroupWork): Seq[WorkerLauncher] =
    Try(provider.workersFor(work)) match {
      case Success(workers) =>
        workers
      case Failure(thrown) =>
        module.addFailure(s"Could not write the files of ${work.forkGroup.description}: $thrown")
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
    ScalaTestWorker.start(module, launcher.worker, eventLogReader(eventLogFile, addRun), output, mayStart = () => !hasHalted()) { tryStart =>
      launcher.launch(eventLogFile, output, tryStart)
    }
  }

  /**
   * Record a test class as not run where no worker is known to have taken it, or where the run of every worker known to
   * have taken it recorded it as not run. Every worker must have ended.
   *
   * Any other class is left out, even where the consolidation then shows nothing of it. Such a class ran, or did not run
   * for another reason, such as the death of its worker. The consolidation shows that death as a failure of the worker.
   *
   * A class that a worker took just before it died, and that [[WorkerClaims.testClassesTaken]] lacks, can be recorded as
   * not run.
   */
  private def recordTestClassesNotRun(plan: WorkPlan, workers: Seq[WorkerLauncher]): Unit =
    Try(workers.flatMap(testClassesTakenAndNotRecordedAsNotRun)) match {
      case Success(takenAndNotRecordedAsNotRun) =>
        module.addTestClassesNotRun(plan.forkGroups.flatMap(_.testClasses).toSet -- takenAndNotRecordedAsNotRun)
      case Failure(thrown) =>
        module.addFailure(s"Could not find out which test classes did not run: $thrown")
    }

  private def testClassesTakenAndNotRecordedAsNotRun(launcher: WorkerLauncher): Set[TestClassName] = {
    val run = moduleResultState.flatMap(_.runs.find(_.worker.contains(launcher.worker)))
    launcher.testClassesTaken -- run.toSeq.flatMap(_.testClassesNotRun)
  }

  private def moduleResultState: Option[ModuleResultState] = consolidation.state.moduleNamed(moduleName)

  private def hasFailed: Boolean = moduleResultState.exists(_.failed)

  // A test class that is not run could have given a test result.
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
   * @param consolidation         the consolidation that takes the module's results
   * @param inputs                the module's settings
   * @param runArguments          the ScalaTest arguments of the module's runs
   * @param moduleDirectory       the module directory
   * @param filesystemIgnoresCase whether two folder names that differ only in case name one folder
   * @param haltOnFailure         whether `scalatest/test` halts on failure
   * @param hasHalted             whether `scalatest/test` has halted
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
    hasHalted:             () => Boolean,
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
      awaitExit = nextToExit => ctx.fork.blocking(nextToExit()),
      hasHalted = hasHalted,
    )
  }
}
