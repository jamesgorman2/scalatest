package org.scalatest.mill

import java.io.PrintStream
import java.nio.file.Path
import mill.api.Logger
import mill.api.Result
import mill.api.SystemStreams
import mill.api.TaskCtx
import mill.javalib.TestModuleUtil
import mill.javalib.api.internal.ZincOp
import org.scalatest.events.TestClassName
import scala.concurrent.Await
import scala.concurrent.ExecutionContext
import scala.concurrent.Future
import scala.concurrent.duration.Duration

private[mill] final class MillWorkerLauncher(
    inputs: JvmTestModuleInputs,
    runArguments: RunArguments,
    classGlobs: Seq[ClassGlob],
    moduleFolder: os.Path,
    taskCtx: TaskCtx,
    workerLog: Logger
) extends WorkerLauncher {

  // An anonymous task's context has no `dest`, and in Mill 1.3.1 test discovery reads `dest`. This context gives
  // discovery the module folder, where the test command places every worker path, as its `dest`.
  private val ctx: TaskCtx = new ModuleFolderTaskCtx(taskCtx, moduleFolder)

  def discover(stdout: PrintStream, stderr: PrintStream): Set[TestClassName] =
    // Without `javaHome`, discovery runs on this thread, and its writes reach `SystemStreams.current` through Mill's
    // process-wide `System.out` and `System.err`. `SystemStreamsUtils.withStreams` would also bind `os.Inherit`, and so
    // send the stderr of a JVM worker subprocess that discovery starts into the capture for the rest of the
    // subprocess's life.
    SystemStreams.current.withValue(new SystemStreams(stdout, stderr, SystemStreams.current.value.in)) {
      inputs.jvmWorker
        .apply(
          ZincOp.GetTestTasks(
            (inputs.runClasspath ++ inputs.testrunnerEntrypointClasspath).map(_.path),
            inputs.testClasspath.map(_.path),
            inputs.testFramework,
            classGlobs.map(_.text),
            runArguments.commandLine,
            inputs.discoveredClasses
          ),
          javaHome = inputs.javaHome
        )(using ctx)
        .map(TestClassName(_))
        .toSet
    }

  def forQueue(layout: WorkerLayout): ForkGroupLauncher = new QueueLauncher(layout)

  def forBatches(layout: WorkerLayout): ForkGroupLauncher = new BatchLauncher(layout)

  def awaitEnd(workerEnd: Future[WorkerProcess]): Unit = ctx.fork.blocking(Await.ready(workerEnd, Duration.Inf))

  private def inModuleFolder(path: PathUnderModule): os.Path = os.Path(path.under(moduleFolder.toNIO))

  private def resultLog(groupFolder: os.Path): os.Path = groupFolder / "result.log"

  private final case class WorkerLaunchContext(ctx: WorkerTaskCtx, testModuleUtil: TestModuleUtil, groupFolder: os.Path)

  private def workerLaunchContext(forkGroup: PlannedForkGroup, runnerArguments: Seq[String], capture: OutputCapture, workerStarting: () => Unit): WorkerLaunchContext = {
    val workerCtx = new WorkerTaskCtx(ctx, workerLog, capture, workerStarting)
    WorkerLaunchContext(workerCtx, inputs.testModuleUtil(runnerArguments, workerCtx), inModuleFolder(forkGroup.folder))
  }

  // Mill 1.3.1 gives a failure for a process only where it exited without writing its `out.json`. Beyond that, the
  // `Result` is ignored: the consolidation decides the test command's result.
  private def processEndedWith(processResult: Result[?]): WorkerProcess =
    processResult match {
      case _: Result.Failure => WorkerProcess.EndedWithoutResult
      case _: Result.Success[?] => WorkerProcess.EndedWithResult
    }

  private final class QueueLauncher(val layout: WorkerLayout) extends ForkGroupLauncher {

    type LaidOut = os.Path

    def layOut(forkGroup: PlannedForkGroup): os.Path =
      inputs.testModuleUtil(runArguments.commandLine, ctx).prepareTestClassesFolder(forkGroup.testClasses.map(_.value), inModuleFolder(forkGroup.folder))

    def launch(
        forkGroup: PlannedForkGroup,
        queue: os.Path,
        worker: PlannedWorker,
        runnerArguments: Seq[String],
        capture: OutputCapture,
        workerStarting: () => Unit
    ): Future[WorkerProcess] = {
      val WorkerLaunchContext(workerCtx, testModuleUtil, groupFolder) = workerLaunchContext(forkGroup, runnerArguments, capture, workerStarting)
      def joinQueue() =
        testModuleUtil.runTestFuture(
          layout.testClassCount,
          layout.forkGroups.size,
          groupFolder,
          queue,
          groupFolder.last,
          forkGroup.workerIndexDigits,
          forkGroup.label.value,
          worker.id.index.value
        )
      val (_, workerEnd) = if (forkGroup.runsQueueWorkerOnThisThread(worker)) workerCtx.runOnThisThread(joinQueue()) else joinQueue()
      workerEnd.map { case (_, _, processResult) => processResult.map(processEndedWith).getOrElse(WorkerProcess.NotStarted) }(using ExecutionContext.parasitic)
    }
  }

  private final class BatchLauncher(val layout: WorkerLayout) extends ForkGroupLauncher {

    type LaidOut = MillWorkerLauncher.BatchSelector

    def layOut(forkGroup: PlannedForkGroup): MillWorkerLauncher.BatchSelector = {
      val groupFolder = inModuleFolder(forkGroup.folder)
      // As Mill 1.3.1 does, each fork group's `result.log` starts as `(0L, 0L)`.
      os.write.over(resultLog(groupFolder), upickle.write((0L, 0L)), createFolders = true)
      if (forkGroup.batchGetsEmptyQueue) {
        val queue = inputs.testModuleUtil(runArguments.commandLine, ctx).prepareTestClassesFolder(Nil, groupFolder)
        val claimFolder = groupFolder / "claim"
        os.makeDir.all(claimFolder)
        MillWorkerLauncher.BatchSelector.EmptyQueue(queue.toNIO, claimFolder.toNIO)
      } else {
        MillWorkerLauncher.BatchSelector.ClassList(forkGroup.testClasses)
      }
    }

    def launch(
        forkGroup: PlannedForkGroup,
        selector: MillWorkerLauncher.BatchSelector,
        worker: PlannedWorker,
        runnerArguments: Seq[String],
        capture: OutputCapture,
        workerStarting: () => Unit
    ): Future[WorkerProcess] = {
      val WorkerLaunchContext(workerCtx, testModuleUtil, groupFolder) = workerLaunchContext(forkGroup, runnerArguments, capture, workerStarting)
      def runProcess(): WorkerProcess =
        processEndedWith(testModuleUtil.callTestRunnerSubprocess(groupFolder, resultLog(groupFolder), selector.toMill, () => ())(using workerCtx))
      if (layout.forksBatchWorkers)
        workerCtx.fork.async(groupFolder, forkGroup.label.value, "", priority = -1)(_ => runProcess())(using workerCtx)
      else
        workerCtx.runOnThisThread(Future.successful(runProcess()))
    }
  }
}

private[mill] object MillWorkerLauncher {

  enum BatchSelector {
    case ClassList(testClasses: Seq[TestClassName])
    case EmptyQueue(queue: Path, claimFolder: Path)

    def toMill: Either[Seq[String], (Option[String], os.Path, os.Path)] =
      this match {
        case ClassList(testClasses) => Left(testClasses.map(_.value))
        case EmptyQueue(queue, claimFolder) => Right((None, os.Path(queue), os.Path(claimFolder)))
      }
  }
}
