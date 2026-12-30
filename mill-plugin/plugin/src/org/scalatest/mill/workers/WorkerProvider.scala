package org.scalatest.mill.workers

import mill.api.{Result, TaskCtx}
import mill.javalib.testrunner.TestResult
import org.scalatest.consolidation.{RunnerArgument, Worker, WorkerIndex, WorkerResultEntry}
import org.scalatest.events.TestClassName
import org.scalatest.mill.arguments.HaltOnFailure
import org.scalatest.mill.output.RunnerOutputCapture

import scala.concurrent.{ExecutionContext, Future}

private[mill] trait WorkerProvider {

  /** Provide the workers for a fork group's test classes, and write the files that those workers read. */
  def workersFor(work: ForkGroupWork): Seq[WorkerLauncher]
}

private[mill] trait WorkerLauncher {

  def worker: Worker

  /** The folder of the worker's files. */
  def directory: os.Path

  /**
   * Starts the worker, unless `requestStart` returns false. If Mill would not fork the worker, runs it to its end before
   * returning.
   *
   * @param eventLogFile the file that the worker writes its events to
   * @param requestStart returns true if the worker is allowed to start. If it returns false, the exit is `NotStarted`. It is
   *                     called on the thread that starts the worker's process, before the process starts and before the
   *                     worker takes a test class.
   */
  def launch(eventLogFile: os.Path, output: RunnerOutputCapture, requestStart: () => Boolean): Future[WorkerExit]

  /**
   * The test classes assigned to the worker. The set is empty if the worker's exit is `NotStarted`, and is complete only
   * after the worker has ended.
   */
  def assignedTestClasses: Set[TestClassName]
}

private[mill] object WorkerProvider {

  /**
   * Provide workers that take their test classes from their fork group's queue, as Mill's test queue does.
   *
   * @param plan            the work of the module
   * @param inputs          the module's settings
   * @param arguments       the ScalaTest arguments of the module's runs
   * @param ctx             the context of the task that runs the module's tests
   * @param toEntry         converts an entry of a worker's result. If it throws an exception or a `LinkageError`, the
   *                        worker fails with it.
   */
  final class Queue(
    plan:            WorkPlan,
    inputs:          JvmTestModuleInputs,
    arguments:       Seq[String],
    haltOnFailure:   HaltOnFailure,
    moduleDirectory: os.Path,
    ctx:             TaskCtx,
    toEntry:         TestResult => WorkerResultEntry = entryOf,
  ) extends WorkerProvider {

    // Mill 1.3.1 forks a worker, in a folder of its own, under test parallelism unless the module queues exactly one test
    // class.
    private val forksWorkers: Boolean = inputs.testParallelism && plan.testClassCount != 1

    def workersFor(work: ForkGroupWork): Seq[WorkerLauncher] = {
      val groupDirectory = moduleDirectory / work.outputDirectory
      val queue = inputs.testModuleUtil(arguments, ctx).prepareTestClassesFolder(work.testClasses.map(_.value), groupDirectory)
      val count = if (forksWorkers) Math.min(ctx.jobs, work.testClasses.size) else 1
      (0 until count).map(index => new Launcher(work, groupDirectory, queue, index, count))
    }

    private final class Launcher(work: ForkGroupWork, groupDirectory: os.Path, queue: os.Path, index: Int, count: Int) extends WorkerLauncher {

      val worker: Worker = Worker(work.forkGroup, WorkerIndex(index))

      val directory: os.Path = if (forksWorkers) groupDirectory / s"worker-${PaddedIndex.of(index, count)}" else groupDirectory

      def launch(eventLogFile: os.Path, output: RunnerOutputCapture, requestStart: () => Boolean): Future[WorkerExit] = {
        val workerCtx = new WorkerTaskCtx(ctx, output, requestStart)
        def joinQueue() =
          inputs
            .testModuleUtil(workerArguments(arguments, eventLogFile, haltOnFailure), workerCtx)
            .runTestFuture(
              plan.testClassCount,
              plan.forkGroups.size,
              groupDirectory,
              queue,
              groupDirectory.last,
              PaddedIndex.digits(count),
              work.label.value,
              index,
            )
        workerCtx.exitOrNotStarted {
          val (_, exit) = if (forksWorkers) joinQueue() else workerCtx.runOnThisThread(joinQueue())
          exit.flatMap { (_, _, processResult) =>
            processResult.fold(Future.successful(WorkerExit.NotStarted))(exitOf(_, toEntry))
          }(using ExecutionContext.parasitic)
        }
      }

      def assignedTestClasses: Set[TestClassName] = new WorkerClaims(directory).testClassesTaken
    }
  }

  /**
   * Provide one worker for each fork group, which runs all its test classes, as Mill does under `testBatchFrameworkTasks`.
   *
   * @param plan            the work of the module
   * @param inputs          the module's settings
   * @param arguments       the ScalaTest arguments of the module's runs
   * @param ctx             the context of the task that runs the module's tests
   * @param toEntry         converts an entry of a worker's result. If it throws an exception or a `LinkageError`, the
   *                        worker fails with it.
   */
  final class Batch(
    plan:            WorkPlan,
    inputs:          JvmTestModuleInputs,
    arguments:       Seq[String],
    haltOnFailure:   HaltOnFailure,
    moduleDirectory: os.Path,
    ctx:             TaskCtx,
    toEntry:         TestResult => WorkerResultEntry = entryOf,
  ) extends WorkerProvider {

    // As Mill 1.3.1 does, whatever the module's `testParallelism`.
    private val forksWorkers: Boolean = plan.forkGroups.size > 1

    def workersFor(work: ForkGroupWork): Seq[WorkerLauncher] = {
      val directory = moduleDirectory / work.outputDirectory
      val resultLog = directory / "result.log"
      os.write.over(resultLog, upickle.write((0L, 0L)), createFolders = true)
      Seq(new Launcher(work, directory, resultLog))
    }

    private final class Launcher(work: ForkGroupWork, val directory: os.Path, resultLog: os.Path) extends WorkerLauncher {

      val worker: Worker = Worker(work.forkGroup, WorkerIndex(0))

      // Stays false if the launch fails before the worker requests its start, so the worker is still assigned its class
      // list.
      @volatile private var wasRefusedStart: Boolean = false

      def launch(eventLogFile: os.Path, output: RunnerOutputCapture, requestStart: () => Boolean): Future[WorkerExit] = {
        def requestStartOrRecordRefusal(): Boolean = {
          val canStart = requestStart()
          wasRefusedStart = !canStart
          canStart
        }
        val workerCtx = new WorkerTaskCtx(ctx, output, () => requestStartOrRecordRefusal())
        def runProcess(): Result[(String, Seq[TestResult])] =
          inputs
            .testModuleUtil(workerArguments(arguments, eventLogFile, haltOnFailure), workerCtx)
            .callTestRunnerSubprocess(directory, resultLog, Left(work.testClasses.map(_.value)), () => ())(using workerCtx)
        workerCtx.exitOrNotStarted {
          val processResult =
            if (forksWorkers)
              workerCtx.fork.async(directory, work.label.value, "", priority = -1)(_ => runProcess())(using workerCtx)
            else
              workerCtx.runOnThisThread(Future.successful(runProcess()))
          processResult.flatMap(exitOf(_, toEntry))(using ExecutionContext.parasitic)
        }
      }

      def assignedTestClasses: Set[TestClassName] = if (wasRefusedStart) Set.empty else work.testClasses.toSet
    }
  }

  private def workerArguments(moduleArguments: Seq[String], eventLogFile: os.Path, haltOnFailure: HaltOnFailure): Seq[String] = {
    val haltArguments = if (haltOnFailure) RunnerArgument.forHaltOnFailure else Nil
    moduleArguments ++ RunnerArgument.forEventLogFile(eventLogFile.toNIO) ++ haltArguments
  }

  /** Converts an entry of a worker's result from the form in which Mill gives it. */
  def entryOf(result: TestResult): WorkerResultEntry = WorkerResultEntry(TestClassName(result.fullyQualifiedName), result.selector)

  // Mill 1.3.1 gives a failure only for a process that exited without writing its `out.json`. The consolidation, not
  // the `Result`, tells whether the tests passed.
  private def exitOf(processResult: Result[(String, Seq[TestResult])], toEntry: TestResult => WorkerResultEntry): Future[WorkerExit] =
    try {
      processResult match {
        case _: Result.Failure => Future.successful(WorkerExit.WithoutResult)
        case Result.Success((_, results)) => Future.successful(WorkerExit.WithResult(results.toVector.map(toEntry)))
      }
    } catch {
      // `TestResult` is internal to Mill, so the conversion throws a `LinkageError` where a Mill release has changed it. If
      // the function of a `flatMap` threw that error, the `Future` would never complete, and the module would wait for ever.
      case thrown: LinkageError => Future.failed(thrown)
    }
}
