package org.scalatest.mill

import java.io.IOException
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.concurrent.CountDownLatch
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ConsolidationState
import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunnerArgument
import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.WorkerIndex
import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.mill.WorkerLayoutFailure.ClassGlobsKeepNoTestClass
import org.scalatest.mill.WorkerLayoutFailure.FilesystemCaseNotChecked
import org.scalatest.mill.WorkerLayoutFailure.ForkGroupsShareProcessFolders
import org.scalatest.mill.WorkerRun.Ending.EndedWithResult
import org.scalatest.mill.WorkerRun.Ending.EndedWithoutResult
import org.scalatest.mill.WorkerRun.Ending.Failed
import org.scalatest.mill.WorkerRun.Ending.StartedNoProcess
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.mutable
import scala.concurrent.Future
import scala.concurrent.duration.DurationInt
import scala.util.Using

final class JvmTestModuleRunSpec extends AnyWordSpec with should.Matchers {

  private val module: ModuleName = ModuleName("core.test")

  private def forkGroupAt(position: Int): PlannedForkGroup =
    PlannedForkGroup(ForkGroup.at(position), ForkGroupLabel.of(position, 2), PathUnderModule(s"group-$position"), Nil, Nil)

  private def workerOf(position: Int, index: Int): Worker = Worker(ForkGroup.at(position), WorkerIndex(index))

  private def layOutAllButTheFirst(forkGroup: PlannedForkGroup): String =
    if (forkGroup == forkGroupAt(0))
      throw new IllegalStateException("disk full")
    else
      s"queue of ${forkGroup.folder.render}"

  private def consolidationEndedAfter(consolidate: Consolidation => Unit): ConsolidationUnderTest = {
    val consolidationUnderTest = new ConsolidationUnderTest
    consolidate(consolidationUnderTest.consolidation)
    consolidationUnderTest.consolidation.end()
    consolidationUnderTest
  }

  private enum LaunchKind {
    case Queue
    case Batch
  }

  private final case class Launch(kind: LaunchKind, worker: Worker, runnerArguments: Seq[String])

  private final class RecordingLauncher(onLaunch: () => Unit = () => (), onAwaitEnd: () => Unit = () => ()) extends WorkerLauncher {

    private val recorded = mutable.ArrayBuffer.empty[Launch]

    def launches: Seq[Launch] = recorded.toSeq

    def discover(stdout: PrintStream, stderr: PrintStream): Set[TestClassName] = Set(TestClassName("samples.A1"), TestClassName("samples.B1"))

    def forQueue(layout: WorkerLayout): ForkGroupLauncher = new RecordingForkGroupLauncher(LaunchKind.Queue, layout)

    def forBatches(layout: WorkerLayout): ForkGroupLauncher = new RecordingForkGroupLauncher(LaunchKind.Batch, layout)

    def awaitEnd(workerEnd: Future[WorkerProcess]): Unit = onAwaitEnd()

    private final class RecordingForkGroupLauncher(kind: LaunchKind, val layout: WorkerLayout) extends ForkGroupLauncher {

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
        recorded += Launch(kind, worker.id, runnerArguments)
        onLaunch()
        Future.successful(WorkerProcess.NotStarted)
      }
    }
  }

  private final class SteppingClock {

    private var millis = 0L

    def now(): Instant = Instant.ofEpochMilli(millis)

    def advance(byMillis: Long): Unit = millis += byMillis
  }

  private val moduleFolder: Path = Path.of("out", "modules", "core.test").toAbsolutePath

  private val forkGroupPerClass: Seq[Seq[TestClassName]] = Seq(Seq(TestClassName("samples.A1")), Seq(TestClassName("samples.B1")))

  private def moduleRun(
      settings: JvmTestModuleRun.WorkerSettings,
      launcher: WorkerLauncher,
      eventLogFileAt: Path => EventLogFile = _ => InMemoryEventLogFile()
  ): JvmTestModuleRun =
    new JvmTestModuleRun(
      module,
      settings,
      RunArguments.from(Nil, Nil),
      Nil,
      moduleFolder,
      launcher,
      StandardCharsets.UTF_8,
      eventLogFileAt,
      _ => true,
      1.millis,
      _ => Right(false)
    )

  "Running a module's workers" when {
    "the module sets testBatchFrameworkTasks" should {
      "launch every worker as a batch" in {
        val launcher = new RecordingLauncher
        moduleRun(JvmTestModuleRun.WorkerSettings(forkGroupPerClass, testBatchFrameworkTasks = true, testParallelism = false, jobs = 1), launcher)
          .execute(new ConsolidationUnderTest().consolidation)
        launcher.launches.map(launch => (launch.kind, launch.worker)) shouldBe Seq(LaunchKind.Batch -> workerOf(0, 0), LaunchKind.Batch -> workerOf(1, 0))
      }
    }

    "the module does not set testBatchFrameworkTasks" should {
      "launch every worker from Mill's test queue" in {
        val launcher = new RecordingLauncher
        moduleRun(JvmTestModuleRun.WorkerSettings(forkGroupPerClass, testBatchFrameworkTasks = false, testParallelism = false, jobs = 1), launcher)
          .execute(new ConsolidationUnderTest().consolidation)
        launcher.launches.map(launch => (launch.kind, launch.worker)) shouldBe Seq(LaunchKind.Queue -> workerOf(0, 0), LaunchKind.Queue -> workerOf(1, 0))
      }
    }

    "each worker takes 10 milliseconds to launch and 100 milliseconds to end" should {
      "time the module from before its first worker launches until after its last worker ends" in {
        val clock = new SteppingClock
        val launcher = new RecordingLauncher(onLaunch = () => clock.advance(10), onAwaitEnd = () => clock.advance(100))
        val consolidationUnderTest = new ConsolidationUnderTest(() => clock.now())
        moduleRun(JvmTestModuleRun.WorkerSettings(forkGroupPerClass, testBatchFrameworkTasks = false, testParallelism = false, jobs = 1), launcher)
          .execute(consolidationUnderTest.consolidation)
        consolidationUnderTest.consolidation.end()
        consolidationUnderTest.outputWithDurations.headOption shouldBe Some("[core.test] (220 milliseconds)")
      }
    }

    "two workers share a fork group under test parallelism" should {
      val settings = JvmTestModuleRun.WorkerSettings(Seq(Seq(TestClassName("samples.A1"), TestClassName("samples.B1"))), testBatchFrameworkTasks = false, testParallelism = true, jobs = 2)
      val firstWorkersEventLog = moduleFolder.resolve("worker-0").resolve(JvmTestModuleRun.eventLogFileName)
      val secondWorkersEventLog = moduleFolder.resolve("worker-1").resolve(JvmTestModuleRun.eventLogFileName)

      "read each worker's event log from the worker's processFolder" in {
        val eventLogsRead = mutable.ArrayBuffer.empty[Path]
        moduleRun(settings, new RecordingLauncher, eventLogFileAt = path => {
          eventLogsRead += path
          InMemoryEventLogFile()
        }).execute(new ConsolidationUnderTest().consolidation)
        eventLogsRead shouldBe Seq(firstWorkersEventLog, secondWorkersEventLog)
      }

      "give each worker the runner argument that names its event log" in {
        val launcher = new RecordingLauncher
        moduleRun(settings, launcher).execute(new ConsolidationUnderTest().consolidation)
        launcher.launches.map(launch => (launch.worker, launch.runnerArguments)) shouldBe Seq(
          workerOf(0, 0) -> RunnerArgument.forEventLogFile(firstWorkersEventLog),
          workerOf(0, 1) -> RunnerArgument.forEventLogFile(secondWorkersEventLog)
        )
      }
    }
  }

  "Handling the outcome of laying out a module's workers" when {
    "two fork groups would share a processFolder" should {
      val sharing = ForkGroupsShareProcessFolders(Seq(SharedProcessFolder(Seq(ForkGroup.at(0), ForkGroup.at(1)), PathUnderModule("samples.A1"))))

      "attach the groups and the folder to the module, without naming the module" in {
        consolidationEndedAfter(consolidation => JvmTestModuleRun.forkGroupLauncherOrReportFailure(consolidation, module, Left(sharing))).outputWithoutSummaryLine shouldBe Seq(
          "[core.test]",
          "  *** MODULE ABORTED ***",
          "    Laying out the workers failed: fork groups 0 and 1 share the processFolder samples.A1"
        )
      }

      "give nothing to launch" in {
        val consolidation = new ConsolidationUnderTest().consolidation
        JvmTestModuleRun.forkGroupLauncherOrReportFailure(consolidation, module, Left(sharing)) shouldBe None
      }
    }

    "checking whether the filesystem ignores case fails" should {
      "attach why the check failed to the module, without naming the module" in {
        val notChecked = FilesystemCaseNotChecked(new IOException("disk full"))
        consolidationEndedAfter(consolidation => JvmTestModuleRun.forkGroupLauncherOrReportFailure(consolidation, module, Left(notChecked))).outputWithoutSummaryLine shouldBe Seq(
          "[core.test]",
          "  *** MODULE ABORTED ***",
          "    Laying out the workers failed: checking whether the filesystem ignores case failed: java.io.IOException: disk full"
        )
      }
    }

    "the class globs keep no class" should {
      val noClassKept = ClassGlobsKeepNoTestClass(Seq(ClassGlob("samples.Gamma*"), ClassGlob("samples.Fast")))

      "attach to the module the failure Mill's testOnly fails with, unprefixed, and show the module with no run" in {
        val consolidationUnderTest = new ConsolidationUnderTest
        val consolidation = consolidationUnderTest.consolidation
        JvmTestModuleRun.forkGroupLauncherOrReportFailure(consolidation, module, Left(noClassKept))
        consolidation.end()
        consolidationUnderTest.outputWithoutSummaryLine shouldBe Seq(
          "[core.test]",
          "  *** MODULE ABORTED ***",
          "    Test selector does not match any test: samples.Gamma* samples.Fast",
          "    Run discoveredTestClasses to see available tests"
        )
        consolidation.state shouldBe ConsolidationState.EndedFailed
      }
    }

    "the workers are laid out" should {
      "give the fork group launcher, attaching nothing to the module" in {
        val consolidation = new ConsolidationUnderTest().consolidation
        val forkGroupLauncher = new RecordingLauncher().forQueue(WorkerLayout(Nil))
        JvmTestModuleRun.forkGroupLauncherOrReportFailure(consolidation, module, Right(forkGroupLauncher)) shouldBe Some(forkGroupLauncher)
        consolidation.end()
        consolidation.state shouldBe ConsolidationState.Ended
      }
    }
  }

  "Reporting, once a module's workers have ended, that its class globs gave no test result" when {
    val classGlobs = Seq(ClassGlob("samples.Alpha1"), ClassGlob("samples.Beta*"))

    def addRunWithAbortedSuite(consolidation: Consolidation): Unit = {
      val suite = """[{"suiteId":"samples.Alpha1","index":0}]"""
      EventLogs.addRunReading(
        consolidation,
        module,
        Seq(
          EventLogs.runStarted,
          s"""{"item":"structure","nodes":[{"id":$suite,"kind":"suite","name":"Alpha1","suiteId":"samples.Alpha1","className":"samples.Alpha1"}]}""",
          s"""{"item":"event","node":$suite,"executions":[1],"event":"SuiteStarting","threadName":"main","timeStamp":1}""",
          s"""{"item":"event","node":$suite,"executions":[1],"event":"SuiteAborted","message":"beforeAll failed","threadName":"main","timeStamp":2}""",
          EventLogs.runEndedCompleted
        )
      )
    }

    def addCompletedRunWithNoSuite(consolidation: Consolidation): Unit =
      EventLogs.addRunReading(consolidation, module, Seq(EventLogs.runStarted, EventLogs.runEndedCompleted))

    def addUnfinishedRunWithNoSuite(consolidation: Consolidation): Unit =
      EventLogs.addRunReading(consolidation, module, Seq(EventLogs.runStarted))

    def consolidationEndedAfterReportingNoTestResult(
        addRun: Consolidation => Unit,
        everyForkGroupLaidOut: Boolean,
        workerEndings: Seq[WorkerRun.Ending]
    ): ConsolidationUnderTest =
      consolidationEndedAfter { consolidation =>
        addRun(consolidation)
        JvmTestModuleRun.reportNoTestResultForClassGlobs(consolidation, module, classGlobs, everyForkGroupLaidOut, workerEndings)
      }

    Seq(
      "every worker of it wrote its result or started no process" -> Seq(EndedWithResult, StartedNoProcess),
      "the JVM of a worker of it ended without writing its result after its run completed" -> Seq(EndedWithResult, EndedWithoutResult)
    ).foreach { case (howTheWorkersEnded, workerEndings) =>
      s"class globs are given, every fork group of the module was laid out, $howTheWorkersEnded, and no run of the module reported a test result" should {
        "attach to the module the failure Mill's testOnly fails with, unprefixed, and fail the consolidation" in {
          val consolidationUnderTest = consolidationEndedAfterReportingNoTestResult(addCompletedRunWithNoSuite, everyForkGroupLaidOut = true, workerEndings)
          consolidationUnderTest.outputWithoutSummaryLine shouldBe Seq(
            "[core.test]",
            "  *** MODULE ABORTED ***",
            "    Test selector does not match any test: samples.Alpha1 samples.Beta*",
            "    Run discoveredTestClasses to see available tests"
          )
          consolidationUnderTest.consolidation.state shouldBe ConsolidationState.EndedFailed
        }
      }
    }

    "class globs are given, every fork group of the module was laid out, every worker of it wrote its result, a run of the module did not finish, and no run of the module reported a test result" should {
      "attach to the module the failure Mill's testOnly fails with" in {
        val consolidationUnderTest =
          consolidationEndedAfterReportingNoTestResult(addUnfinishedRunWithNoSuite, everyForkGroupLaidOut = true, Seq(EndedWithResult, EndedWithResult))
        consolidationUnderTest.output should contain("    Test selector does not match any test: samples.Alpha1 samples.Beta*")
      }
    }

    "class globs are given, a fork group of the module failed to lay out and no run of the module reported a test result" should {
      "attach nothing to the module" in {
        val consolidationUnderTest = consolidationEndedAfterReportingNoTestResult(addCompletedRunWithNoSuite, everyForkGroupLaidOut = false, Seq(EndedWithResult))
        consolidationUnderTest.outputWithoutSummaryLine shouldBe Seq("[core.test]")
      }
    }

    "class globs are given, a worker of the module failed to start or run and no run of the module reported a test result" should {
      "attach nothing to the module" in {
        val consolidationUnderTest = consolidationEndedAfterReportingNoTestResult(addCompletedRunWithNoSuite, everyForkGroupLaidOut = true, Seq(EndedWithResult, Failed))
        consolidationUnderTest.outputWithoutSummaryLine shouldBe Seq("[core.test]")
      }
    }

    "class globs are given, the JVM of a worker of the module ended without writing its result before its run finished, and no run of the module reported a test result" should {
      "not attach the failure Mill's testOnly fails with" in {
        val consolidationUnderTest =
          consolidationEndedAfterReportingNoTestResult(addUnfinishedRunWithNoSuite, everyForkGroupLaidOut = true, Seq(EndedWithResult, EndedWithoutResult))
        consolidationUnderTest.output.filter(_.contains("Test selector does not match any test")) shouldBe empty
      }
    }

    "class globs are given, the JVM of a worker of the module ended without writing its result before any run existed in it, and no run of the module reported a test result" should {
      "not attach the failure Mill's testOnly fails with" in {
        val consolidationUnderTest =
          consolidationEndedAfterReportingNoTestResult(_.addProcessEndedBeforeAnyRun(module), everyForkGroupLaidOut = true, Seq(EndedWithoutResult))
        consolidationUnderTest.output.filter(_.contains("Test selector does not match any test")) shouldBe empty
      }
    }

    "class globs are given, only another module has ended abnormally, the JVM of a worker of the module ended without writing its result after its run completed, and no run of the module reported a test result" should {
      "attach to the module the failure Mill's testOnly fails with" in {
        val consolidationUnderTest = consolidationEndedAfterReportingNoTestResult(
          consolidation => {
            consolidation.addModuleFailure(ModuleName("other.test"), "other.test.compile failed")
            addCompletedRunWithNoSuite(consolidation)
          },
          everyForkGroupLaidOut = true,
          Seq(EndedWithResult, EndedWithoutResult)
        )
        consolidationUnderTest.outputWithoutSummaryLine shouldBe Seq(
          "[core.test]",
          "  *** MODULE ABORTED ***",
          "    Test selector does not match any test: samples.Alpha1 samples.Beta*",
          "    Run discoveredTestClasses to see available tests",
          "[other.test]",
          "  *** MODULE ABORTED ***",
          "    other.test.compile failed"
        )
      }
    }

    "class globs are given and a run of the module reported a suite as aborted" should {
      "not attach the failure Mill's testOnly fails with" in {
        val consolidationUnderTest = consolidationEndedAfterReportingNoTestResult(addRunWithAbortedSuite, everyForkGroupLaidOut = true, Seq(EndedWithResult))
        consolidationUnderTest.output.filter(_.contains("Test selector does not match any test")) shouldBe empty
      }
    }

    "no class glob is given and no run of the module reported a test result" should {
      "attach nothing to the module, leaving the consolidation unfailed" in {
        val consolidation = new ConsolidationUnderTest().consolidation
        addCompletedRunWithNoSuite(consolidation)
        JvmTestModuleRun.reportNoTestResultForClassGlobs(consolidation, module, Nil, everyForkGroupLaidOut = true, Seq(EndedWithResult))
        consolidation.end()
        consolidation.state shouldBe ConsolidationState.Ended
      }
    }
  }

  "Capturing what a module's test discovery writes" when {
    "discovery writes lines to Console and to the streams it is given" should {
      "attach each line to the module, tagged with its stream, in the order written" in {
        consolidationEndedAfter { consolidation =>
          JvmTestModuleRun.attachingDiscoveryOutput(consolidation, module, StandardCharsets.UTF_8) { (stdout, stderr) =>
            Console.out.println("loading samples.Noisy")
            stderr.println("warn: slow discovery")
            stdout.print("last line")
          }
        }.outputWithoutSummaryLine shouldBe Seq(
          "[core.test]",
          "  [stdout] loading samples.Noisy",
          "  [stderr] warn: slow discovery",
          "  [stdout] last line"
        )
      }

      "give what discovery returns" in {
        val consolidation = new ConsolidationUnderTest().consolidation
        JvmTestModuleRun.attachingDiscoveryOutput(consolidation, module, StandardCharsets.UTF_8)((_, _) => Set("samples.Noisy")) shouldBe Set("samples.Noisy")
      }
    }

    "discovery throws after writing a line" should {
      "attach that line to the module and rethrow what discovery threw" in {
        val consolidationUnderTest = new ConsolidationUnderTest
        val consolidation = consolidationUnderTest.consolidation
        val thrown = the[ExceptionInInitializerError] thrownBy {
          JvmTestModuleRun.attachingDiscoveryOutput(consolidation, module, StandardCharsets.UTF_8) { (_, _) =>
            Console.out.println("loading samples.Noisy")
            throw new ExceptionInInitializerError("samples.Noisy failed to initialize")
          }
        }
        consolidation.end()
        (thrown.getMessage, consolidationUnderTest.outputWithoutSummaryLine) shouldBe
          (("samples.Noisy failed to initialize", Seq("[core.test]", "  [stdout] loading samples.Noisy")))
      }
    }

    "a thread that discovery started writes after discovery returns" should {
      "attach nothing that thread writes to the module" in {
        val consolidationUnderTest = new ConsolidationUnderTest
        val consolidation = consolidationUnderTest.consolidation
        val discoveryReturned = new CountDownLatch(1)
        val lateWriter = JvmTestModuleRun.attachingDiscoveryOutput(consolidation, module, StandardCharsets.UTF_8) { (_, _) =>
          Console.out.println("during discovery")
          val writer = new Thread(() => {
            discoveryReturned.await()
            Console.out.println("after discovery")
            Console.err.println("after discovery")
          })
          writer.start()
          writer
        }
        discoveryReturned.countDown()
        lateWriter.join()
        consolidation.end()
        consolidationUnderTest.outputWithoutSummaryLine shouldBe Seq("[core.test]", "  [stdout] during discovery")
      }
    }
  }

  "Checking whether the filesystem ignores case" when {
    "the folder exists" should {
      "give whether a file is found under its name in upper case, and leave the folder empty" in {
        TemporaryFolder.within("case-check") { folder =>
          val ignoresCase = JvmTestModuleRun.filesystemIgnoresCase(folder)
          val emptied = Using.resource(Files.list(folder))(_.count() == 0)
          Files.createFile(folder.resolve("file"))
          val foundInUpperCase = Files.exists(folder.resolve("FILE"))
          (ignoresCase, emptied) shouldBe ((Right(foundInUpperCase), true))
        }
      }
    }

    "the folder is missing" should {
      "give the failure, naming the IOException that caused it" in {
        TemporaryFolder.within("case-check") { parent =>
          val folder = parent.resolve("missing")
          JvmTestModuleRun.filesystemIgnoresCase(folder).left.map(_.message) shouldBe Left(
            s"checking whether the filesystem ignores case failed: java.nio.file.NoSuchFileException: ${folder.resolve("case-probe")}"
          )
        }
      }
    }
  }

  "Laying out a module's fork groups" when {
    "laying out the first of two fork groups throws" should {
      "attach what it threw to the module, naming the first fork group, and fail the consolidation" in {
        val consolidationUnderTest = new ConsolidationUnderTest
        val consolidation = consolidationUnderTest.consolidation
        JvmTestModuleRun.layOutForkGroups(consolidation, module, Seq(forkGroupAt(0), forkGroupAt(1)))(layOutAllButTheFirst)
        consolidation.end()
        consolidationUnderTest.outputWithoutSummaryLine shouldBe Seq(
          "[core.test]",
          "  *** MODULE ABORTED ***",
          "    Laying out fork group 0 failed: java.lang.IllegalStateException: disk full"
        )
        consolidation.state shouldBe ConsolidationState.EndedFailed
      }

      "keep only the second fork group, with what laying it out returned" in {
        val consolidation = new ConsolidationUnderTest().consolidation
        JvmTestModuleRun.layOutForkGroups(consolidation, module, Seq(forkGroupAt(0), forkGroupAt(1)))(layOutAllButTheFirst) shouldBe Seq(forkGroupAt(1) -> "queue of group-1")
      }
    }
  }
}
