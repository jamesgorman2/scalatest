package org.scalatest.mill

import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Path
import java.time.Instant
import org.scalatest.events.TestClassName
import org.scalatest.tools.TestEventLogArgument
import scala.collection.mutable
import scala.concurrent.Future

/**
 * Mill's test discovery and test workers for one module, in memory.
 *
 * Discovery finds each sample suite's class. A worker runs its share of its fork group's classes: under test
 * parallelism, the classes in the positions its index picks among the group's workers. It runs only the tests that the
 * `-z` values of its runner arguments name, as ScalaTest does. It writes each test's stdout lines to its capture, then
 * the run's test event log, timed by the clock, to the file its runner arguments name. Like Mill, it starts no process
 * where it has no class to run and is not its group's first worker, and it cannot start where a `testargs` file is
 * already in its processFolder.
 */
private[mill] final class SampleWorkerLauncher(
    suites: Seq[SampleSuite],
    eventLogs: InMemoryEventLogFiles,
    now: () => Instant,
    moduleFolder: Path
) extends WorkerLauncher {

  private val launchedWorkers = mutable.Buffer.empty[SampleWorkerLauncher.Launch]
  private val foldersHoldingTestargs = mutable.Set.empty[PathUnderModule]

  /** Each worker started, in the order started, with the runner arguments it was given. */
  def launches: Seq[SampleWorkerLauncher.Launch] = synchronized(launchedWorkers.toSeq)

  /** Leaves a `testargs` file in the processFolder, as a test can. */
  def leaveTestargsIn(processFolder: PathUnderModule): Unit = synchronized(foldersHoldingTestargs += processFolder)

  def discover(stdout: PrintStream, stderr: PrintStream): Set[TestClassName] = suites.map(_.className).toSet

  def forQueue(layout: WorkerLayout): ForkGroupLauncher = new SampleForkGroupLauncher(layout)

  def forBatches(layout: WorkerLayout): ForkGroupLauncher = new SampleForkGroupLauncher(layout)

  def awaitEnd(workerEnd: Future[WorkerProcess]): Unit = ()

  private def run(forkGroup: PlannedForkGroup, worker: PlannedWorker, runnerArguments: Seq[String], capture: OutputCapture): WorkerProcess = {
    val workerCount = forkGroup.workers.size
    val classes = forkGroup.testClasses.zipWithIndex.collect { case (testClass, position) if position % workerCount == worker.id.index.value => testClass }
    if (classes.isEmpty && worker.id.index.value > 0)
      WorkerProcess.NotStarted
    else {
      val suitesRun = classes.flatMap(testClass => suites.find(_.className == testClass)).map(keepingTestsNamedBy(runnerArguments))
      suitesRun.flatMap(_.tests).flatMap(_.stdoutLines).foreach { line =>
        val bytes = s"$line\n".getBytes(StandardCharsets.UTF_8)
        capture.stdout(bytes, bytes.length)
      }
      eventLogs.append(eventLogFileNamedBy(runnerArguments), SampleSuite.runTimed(suitesRun, now).map(_ + "\n").mkString)
      WorkerProcess.EndedWithResult
    }
  }

  private def keepingTestsNamedBy(runnerArguments: Seq[String])(suite: SampleSuite): SampleSuite =
    valuesOf("-z", runnerArguments).foldLeft(suite)((kept, text) => kept.withTestsNamesContaining(text))

  private def eventLogFileNamedBy(runnerArguments: Seq[String]): Path =
    Path.of(TestEventLogArgument.fileAfterFlag(runnerArguments.dropWhile(argument => !TestEventLogArgument.isFlag(argument)).drop(1).iterator))

  private def valuesOf(flag: String, runnerArguments: Seq[String]): Seq[String] =
    runnerArguments.sliding(2).collect { case Seq(`flag`, value) => value }.toSeq

  private final class SampleForkGroupLauncher(val layout: WorkerLayout) extends ForkGroupLauncher {

    type LaidOut = Unit

    def layOut(forkGroup: PlannedForkGroup): Unit = ()

    def launch(
        forkGroup: PlannedForkGroup,
        laidOut: Unit,
        worker: PlannedWorker,
        runnerArguments: Seq[String],
        capture: OutputCapture,
        workerStarting: () => Unit
    ): Future[WorkerProcess] = {
      val testargsLeft = SampleWorkerLauncher.this.synchronized {
        launchedWorkers += SampleWorkerLauncher.Launch(worker, runnerArguments)
        foldersHoldingTestargs.contains(worker.processFolder)
      }
      if (testargsLeft) {
        throw new FileAlreadyExistsException(worker.processFolder.under(moduleFolder).resolve("testargs").toString)
      }
      workerStarting()
      Future.successful(run(forkGroup, worker, runnerArguments, capture))
    }
  }
}

private[mill] object SampleWorkerLauncher {

  final case class Launch(worker: PlannedWorker, runnerArguments: Seq[String])
}
