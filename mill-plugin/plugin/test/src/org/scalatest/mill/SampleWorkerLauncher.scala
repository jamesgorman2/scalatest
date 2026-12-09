package org.scalatest.mill

import java.io.PrintStream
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
 * Discovery finds each sample suite's class. A worker runs its fork group's classes as ScalaTest runs them given its
 * runner arguments, keeping only:
 *
 *  - the suites that their `-s` values name, where any are given
 *  - the tests tagged with a tag that their `-n` values name, where any are given
 *  - the tests that their `-z` values name, where any are given
 *
 * Where they hold an `-o` argument, ScalaTest's standard-output reporter writes each test's line and the run's
 * `Run completed in` line through Mill's test logger to Mill's console. The worker writes each test's stdout lines to
 * its capture, then the run's test event log, timed by the clock, to the file its runner arguments name. Like Mill, it
 * cannot start where a `testargs` file is already in its processFolder.
 */
private[mill] final class SampleWorkerLauncher(
    suites: Seq[SampleSuite],
    eventLogs: InMemoryEventLogFiles,
    now: () => Instant,
    moduleFolder: Path,
    writeToConsole: String => Unit
) extends WorkerLauncher {

  private val launched = mutable.Buffer.empty[PlannedWorker]
  private val foldersHoldingTestargs = mutable.Set.empty[PathUnderModule]

  def launchedWorkers: Seq[PlannedWorker] = synchronized(launched.toSeq)

  def leaveTestargsIn(processFolder: PathUnderModule): Unit = synchronized(foldersHoldingTestargs += processFolder)

  def discover(stdout: PrintStream, stderr: PrintStream): Set[TestClassName] = suites.map(_.className).toSet

  def forQueue(layout: WorkerLayout): ForkGroupLauncher = new SampleForkGroupLauncher(layout)

  def forBatches(layout: WorkerLayout): ForkGroupLauncher = new SampleForkGroupLauncher(layout)

  def awaitEnd(workerEnd: Future[WorkerProcess]): Unit = ()

  private def run(forkGroup: PlannedForkGroup, runnerArguments: Seq[String], capture: OutputCapture): WorkerProcess = {
    val suitesRun = forkGroup.testClasses
      .flatMap(testClass => suites.find(_.className == testClass))
      .filter(isNamedBy(runnerArguments))
      .map(keepingTestsTaggedBy(runnerArguments))
      .map(keepingTestsNamedBy(runnerArguments))
    suitesRun.flatMap(_.tests).flatMap(_.stdoutLines).foreach(line => OutputCaptureWriter.writeStdout(capture, s"$line\n"))
    eventLogs.append(eventLogFileNamedBy(runnerArguments), SampleSuite.run(suitesRun, now).map(_ + "\n").mkString)
    if (runnerArguments.exists(_.startsWith("-o"))) {
      suitesRun.flatMap(_.tests).foreach(test => writeToConsole(s"- ${test.name}"))
      writeToConsole("Run completed in 12 milliseconds.")
    }
    WorkerProcess.EndedWithResult
  }

  private def isNamedBy(runnerArguments: Seq[String])(suite: SampleSuite): Boolean = {
    val named = valuesOf("-s", runnerArguments)
    named.isEmpty || named.contains(suite.className.value)
  }

  private def keepingTestsTaggedBy(runnerArguments: Seq[String])(suite: SampleSuite): SampleSuite = {
    val tags = valuesOf("-n", runnerArguments).map(TagName(_))
    if (tags.isEmpty) suite else suite.keepingTestsTaggedWithAnyOf(tags)
  }

  private def keepingTestsNamedBy(runnerArguments: Seq[String])(suite: SampleSuite): SampleSuite =
    valuesOf("-z", runnerArguments).foldLeft(suite)((kept, text) => kept.keepingTestsWhoseNamesContain(text))

  private def eventLogFileNamedBy(runnerArguments: Seq[String]): Path = Path.of(valuesOf(TestEventLogArgument.flag, runnerArguments).head)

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
        launched += worker
        foldersHoldingTestargs.contains(worker.processFolder)
      }
      if (testargsLeft) {
        throw new FileAlreadyExistsException(worker.processFolder.under(moduleFolder).resolve("testargs").toString)
      }
      workerStarting()
      Future.successful(run(forkGroup, runnerArguments, capture))
    }
  }
}
