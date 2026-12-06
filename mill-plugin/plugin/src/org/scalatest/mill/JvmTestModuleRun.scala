package org.scalatest.mill

import java.io.IOException
import java.io.PrintStream
import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.Path
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunProcess
import org.scalatest.consolidation.RunnerArgument
import org.scalatest.events.TestClassName
import org.scalatest.mill.WorkerLayoutFailure.FilesystemCaseNotChecked
import scala.concurrent.Future
import scala.concurrent.duration.FiniteDuration
import scala.util.Failure
import scala.util.Success
import scala.util.Try

private[mill] final class JvmTestModuleRun(
    module: ModuleName,
    settings: JvmTestModuleRun.WorkerSettings,
    runArguments: RunArguments,
    classGlobs: Seq[ClassGlob],
    moduleFolder: Path,
    launcher: WorkerLauncher,
    workerCharset: Charset,
    eventLogFileAt: Path => EventLogFile,
    processHasExited: RunProcess => Boolean,
    eventLogPollInterval: FiniteDuration,
    filesystemIgnoresCase: Path => Either[FilesystemCaseNotChecked, Boolean]
) {

  def execute(consolidation: Consolidation): Unit =
    JvmTestModuleRun
      .forkGroupLauncherOrReportFailure(consolidation, module, layOutWorkers(consolidation))
      .foreach(forkGroupLauncher => runWorkers(consolidation, forkGroupLauncher))

  private def layOutWorkers(consolidation: Consolidation): Either[WorkerLayoutFailure, ForkGroupLauncher] = {
    val moduleFolderIgnoresCase = () => filesystemIgnoresCase(moduleFolder)
    // As Mill 1.3.1 does, batch workers run, without discovery, the classes in each fork group's `testForkGrouping` list
    // that the class globs match.
    if (settings.testBatchFrameworkTasks)
      WorkerLayout.ofBatches(settings.forkGroups, classGlobs, moduleFolderIgnoresCase).map(launcher.forBatches)
    else
      WorkerLayout
        .ofQueue(settings.forkGroups, discoveredTestClasses(consolidation), classGlobs, settings.testParallelism, settings.jobs, moduleFolderIgnoresCase)
        .map(launcher.forQueue)
  }

  private def runWorkers(consolidation: Consolidation, forkGroupLauncher: ForkGroupLauncher): Unit = {
    val laidOutForkGroups = JvmTestModuleRun.layOutForkGroups(consolidation, module, forkGroupLauncher.layout.forkGroups)(forkGroupLauncher.layOut)
    consolidation.startModule(module)
    val workers = laidOutForkGroups.flatMap { case (forkGroup, laidOut) => forkGroup.workers.map(plannedWorker => (forkGroup, laidOut, plannedWorker)) }
    val workerRuns = WorkerRun.startEach(workers) { case (forkGroup, laidOut, plannedWorker) =>
      startWorker(consolidation, plannedWorker) { (runnerArguments, capture, workerStarting) =>
        forkGroupLauncher.launch(forkGroup, laidOut, plannedWorker, runnerArguments, capture, workerStarting)
      }
    }
    val workerEndings = WorkerRun.endEach(workerRuns)(launcher.awaitEnd)
    consolidation.endModule(module)
    JvmTestModuleRun.reportNoTestResultForClassGlobs(
      consolidation,
      module,
      classGlobs,
      everyForkGroupLaidOut = laidOutForkGroups.size == forkGroupLauncher.layout.forkGroups.size,
      workerEndings
    )
  }

  private def discoveredTestClasses(consolidation: Consolidation): Set[TestClassName] =
    // With or without `javaHome`, Mill's JVM encodes each of discovery's writes with its default charset, so the
    // capture decodes with it too.
    JvmTestModuleRun.attachingDiscoveryOutput(consolidation, module, Charset.defaultCharset())(launcher.discover)

  private def startWorker(consolidation: Consolidation, plannedWorker: PlannedWorker)(
      launch: (Seq[String], OutputCapture, () => Unit) => Future[WorkerProcess]
  ): WorkerRun = {
    val eventLogFile = plannedWorker.processFolder.under(moduleFolder).resolve(JvmTestModuleRun.eventLogFileName)
    val capture = new OutputCapture(workerCharset)
    val reader = new EventLogReader(
      eventLogFileAt(eventLogFile),
      readRun =>
        consolidation.addRun(module, Some(plannedWorker.id)) { feed =>
          capture.addTo(feed.add)
          readRun(feed)
        },
      () => consolidation.addProcessEndedBeforeAnyRun(module),
      processHasExited,
      eventLogPollInterval
    )
    val workerRun = new WorkerRun(consolidation, module, plannedWorker.description, reader, capture)
    workerRun.start(workerStarting => launch(runArguments.commandLine ++ RunnerArgument.forEventLogFile(eventLogFile), capture, workerStarting))
    workerRun
  }
}

private[mill] object JvmTestModuleRun {

  // Mill writes no file of this name in a worker's `processFolder`.
  val eventLogFileName: String = "scalatest-event-log.jsonl"

  final case class WorkerSettings(forkGroups: Seq[Seq[TestClassName]], testBatchFrameworkTasks: Boolean, testParallelism: Boolean, jobs: Int)

  def filesystemIgnoresCase(folder: Path): Either[FilesystemCaseNotChecked, Boolean] =
    try {
      val probe = Files.createFile(folder.resolve("case-probe"))
      try {
        Right(Files.exists(folder.resolve("CASE-PROBE")))
      } finally {
        Files.delete(probe)
      }
    } catch {
      case failure: IOException => Left(new FilesystemCaseNotChecked(failure))
    }

  def attachingDiscoveryOutput[T](consolidation: Consolidation, module: ModuleName, charset: Charset)(
      discover: (PrintStream, PrintStream) => T
  ): T = {
    val capture = new OutputCapture(charset)
    val stdout = capture.stdoutPrintStream()
    val stderr = capture.stderrPrintStream()
    try {
      // With `javaHome`, discovery runs in a JVM worker subprocess, which forwards its writes to this thread's `Console`.
      Console.withOut(stdout) {
        Console.withErr(stderr) {
          discover(stdout, stderr)
        }
      }
    } finally {
      // A thread that discovery started inherits these streams, and may write after discovery has returned or thrown.
      capture.stopAndTakeLines().foreach(line => consolidation.addModuleOutput(module, line))
    }
  }

  def forkGroupLauncherOrReportFailure(
      consolidation: Consolidation,
      module: ModuleName,
      outcomeOfLayingOut: Either[WorkerLayoutFailure, ForkGroupLauncher]
  ): Option[ForkGroupLauncher] =
    outcomeOfLayingOut.fold(
      failure => {
        consolidation.addModuleFailure(module, failure.moduleMessage)
        None
      },
      forkGroupLauncher => Some(forkGroupLauncher)
    )

  def reportNoTestResultForClassGlobs(
      consolidation: Consolidation,
      module: ModuleName,
      classGlobs: Seq[ClassGlob],
      everyForkGroupLaidOut: Boolean,
      workerEndings: Seq[WorkerRun.Ending]
  ): Unit = {
    // Fails the module as Mill 1.3.1's `testOnly` does where its class globs gave no test result once the workers
    // ended. The consolidation, not the result Mill gives for each worker, tells whether a test result reached it.
    // Mill skips this check where a fork group failed to lay out, a worker failed to start or run, or a worker ended
    // without writing its result. The test command skips it for such a worker only where the module has ended
    // abnormally, as where a run of it is aborted or stopped, so that the module still fails where Mill's does.
    // `runWorkers` calls this once `WorkerRun.end` has told each run whether its worker wrote its result. A run that
    // reported that it completed before its worker ended without writing its result is therefore already aborted with
    // reason process failed.
    val missingTestResultExplained =
      !everyForkGroupLaidOut ||
        workerEndings.contains(WorkerRun.Ending.Failed) ||
        (workerEndings.contains(WorkerRun.Ending.EndedWithoutResult) && consolidation.hasEndedAbnormally(module))
    if (classGlobs.nonEmpty && !missingTestResultExplained && !consolidation.hasTestResult(module)) {
      consolidation.addModuleFailure(module, ClassGlob.noTestMatchedMessage(classGlobs))
    }
  }

  def layOutForkGroups[LaidOut](consolidation: Consolidation, module: ModuleName, forkGroups: Seq[PlannedForkGroup])(
      layOut: PlannedForkGroup => LaidOut
  ): Seq[(PlannedForkGroup, LaidOut)] = {
    val attempts = forkGroups.map(forkGroup => forkGroup -> Try(layOut(forkGroup)))
    attempts.foreach {
      case (forkGroup, Failure(throwable)) => consolidation.addModuleFailure(module, s"Laying out ${forkGroup.description} failed: $throwable")
      case (_, Success(_)) => ()
    }
    attempts.collect { case (forkGroup, Success(laidOut)) => forkGroup -> laidOut }
  }
}
