package org.scalatest.mill.workers

import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import org.scalatest.concurrent.Eventually
import org.scalatest.concurrent.Signaler
import org.scalatest.concurrent.ThreadSignaler
import org.scalatest.concurrent.TimeLimits
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.consolidation.testresults.state.NodeResultState.NotRunReason
import org.scalatest.consolidation.testresults.state.RunResultStateBuilder
import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.mill.CapturedWorkerOutput.underRunOne
import org.scalatest.mill.ConsolidationUnderTest
import org.scalatest.mill.EventLogReaderThreads
import org.scalatest.mill.EventLogs.*
import org.scalatest.mill.HumanReadableLines
import org.scalatest.mill.InMemoryEventLogFile
import org.scalatest.mill.RunnerOutputCaptureWriter.writeStdout
import org.scalatest.mill.Workers.workerOf
import org.scalatest.mill.eventlog.EventLogReader
import org.scalatest.mill.output.RunnerOutputCapture
import org.scalatest.time.Seconds
import org.scalatest.time.Span
import org.scalatest.wordspec.AnyWordSpec
import scala.concurrent.Future
import scala.concurrent.Promise
import scala.concurrent.duration.DurationInt

final class ScalaTestWorkerSpec extends AnyWordSpec with should.Matchers with Eventually with TimeLimits {

  override implicit val patienceConfig: PatienceConfig = PatienceConfig(timeout = Span(5, Seconds))

  private implicit val signaler: Signaler = ThreadSignaler

  private final class WorkerFixture(eventLogFile: InMemoryEventLogFile = InMemoryEventLogFile()) {
    private val consolidationUnderTest = new ConsolidationUnderTest
    private val module = consolidationUnderTest.module(ModuleName("core.test"))
    val output: RunnerOutputCapture = new RunnerOutputCapture(StandardCharsets.UTF_8)
    @volatile var processHasExited: () => Boolean = () => true
    @volatile var testClassesTaken: () => Set[TestClassName] = () => Set.empty
    val reader: EventLogReader =
      new EventLogReader(eventLogFile, () => addCapturedRun(), addEvent = _.add(_), _ => processHasExited(), pollInterval = 1.millis)

    /** Start the worker, whose process starts, then does what `launch` does. */
    def start(launch: => Future[WorkerExit]): ScalaTestWorker =
      ScalaTestWorker.start(module, workerOf(1), reader, output, () => testClassesTaken(), canStart = () => true) { requestStart =>
        requestStart()
        launch
      }

    def startWithoutMillStartingItsProcess(launch: => Future[WorkerExit]): ScalaTestWorker =
      ScalaTestWorker.start(module, workerOf(1), reader, output, () => testClassesTaken(), canStart = () => true)(_ => launch)

    def startWhenNotAllowed(): ScalaTestWorker =
      ScalaTestWorker.start(module, workerOf(1), reader, output, () => testClassesTaken(), canStart = () => false) { requestStart =>
        Future.successful(if (requestStart()) WorkerExit.WithResult else WorkerExit.NotStarted)
      }

    def startWithMillStartingItsProcessLater(launch: => Future[WorkerExit]): (ScalaTestWorker, () => Boolean) = {
      val millStartsProcess = new AtomicReference[() => Boolean](() => true)
      val worker = ScalaTestWorker.start(module, workerOf(1), reader, output, () => testClassesTaken(), canStart = () => true) { requestStart =>
        millStartsProcess.set(requestStart)
        launch
      }
      (worker, millStartsProcess.get())
    }

    def awaitExitAndRecordEnd(worker: ScalaTestWorker): Unit =
      failAfter(patienceConfig.timeout) {
        val exited = new CountDownLatch(1)
        worker.onExit(() => exited.countDown())
        exited.await()
        worker.recordEnd()
      }

    def awaitReaderEnd(): Unit = failAfter(patienceConfig.timeout)(reader.awaitEnd())

    def runToEnd(launch: => Future[WorkerExit]): Unit = {
      awaitExitAndRecordEnd(start(launch))
      endConsolidation()
    }

    def endConsolidation(): Unit = consolidationUnderTest.end()

    def planTestClass(testClass: TestClassName): Unit = module.addTestClasses(Seq(testClass))

    /**
     * Records the end of the module's last worker, after `scalatest/test` has halted on a failure. Each planned test class
     * that is not assigned to a worker is then not run with the reason halt on failure.
     */
    def endWorkersAfterHalting(): Unit = module.workersEnded(halted = true)

    def append(eventLog: String): Unit = eventLogFile.append(eventLog)

    def readerThreads: Int = EventLogReaderThreads.countOf(eventLogFile)

    def state: ConsolidatedTestResultState = consolidationUnderTest.consolidation.state

    def runsAdded: Int = state.modules.map(_.runs.size).sum

    def reasonsNotRun: Seq[NotRunReason] = state.modules.flatMap(_.testClassesNotRun).map(_.reason)

    def moduleFailures: Seq[String] = state.modules.flatMap(_.attachments.failures)

    def runOutcomes: Seq[Option[NodeResultState]] = state.modules.flatMap(_.runs).map(_.outcome)

    def outputWithoutSummaryLine: Seq[String] = consolidationUnderTest.outputWithoutSummaryLine

    private def addCapturedRun(): RunResultStateBuilder = {
      val run = module.addRun(None)
      output.addTo(run)
      run
    }
  }

  private val exitedWithResult: Future[WorkerExit] = Future.successful(WorkerExit.WithResult)

  private val invoice: TestClassName = TestClassName("samples.InvoiceSuite")

  private def unendingWorker: Future[WorkerExit] = Promise[WorkerExit]().future

  "Running a worker" when {
    "its event log file never becomes readable" should {
      "attach what reading threw to the run, naming the worker, and fail the consolidation" in {
        val eventLogFile = InMemoryEventLogFile.neverOpening(holding = completedRun)
        val fixture = new WorkerFixture(eventLogFile)
        fixture.runToEnd(exitedWithResult)
        fixture.outputWithoutSummaryLine shouldBe Seq(
          "[core.test]",
          "  Run 1:",
          "    *** RUN ABORTED ***",
          s"      Could not read the event log of worker 0 of fork group 1: java.io.FileNotFoundException: ${eventLogFile.name} (The process cannot access the file because it is being used by another process)"
        )
        fixture.state.failed shouldBe true
      }
    }

    "a line of its event log cannot be decoded" should {
      "attach to the run a failure naming the worker, the line and why, and fail the consolidation" in {
        val fixture = new WorkerFixture(InMemoryEventLogFile.holding(runWithUndecodableLine))
        fixture.processHasExited = () => false
        fixture.runToEnd(exitedWithResult)
        fixture.outputWithoutSummaryLine shouldBe Seq(
          "[core.test]",
          "  Run 1:",
          "    *** RUN ABORTED ***",
          "      Could not read the event log of worker 0 of fork group 1: org.scalatest.events.MalformedTestEventLogException: no value starts at offset 0, in not an event"
        )
        fixture.state.failed shouldBe true
      }
    }

    Seq[(String, () => Future[WorkerExit])](
      "starting the worker throws" -> (() => throw new IllegalStateException("claim log unreadable")),
      "the worker started on a future fails, as where Mill's poll of claim.log throws," -> (() => Future.failed(new IllegalStateException("claim log unreadable")))
    ).foreach { case (howTheWorkerFails, fail) =>
      s"$howTheWorkerFails after the worker wrote an unterminated line, and its process goes on to finish that line before it exits" should {
        "capture the line whole" in {
          val fixture = new WorkerFixture(InMemoryEventLogFile.holding(completedRun))
          fixture.processHasExited = () => {
            writeStdout(fixture.output, " rest\n")
            true
          }
          fixture.runToEnd {
            writeStdout(fixture.output, "partial")
            fail()
          }
          HumanReadableLines.withoutColourOrIndent(underRunOne(fixture.outputWithoutSummaryLine)).filter(_.startsWith("[stdout]")) shouldBe Seq("[stdout] partial rest")
        }
      }
    }

    "the worker ends normally after it wrote an unterminated line" should {
      "capture that line" in {
        val fixture = new WorkerFixture(InMemoryEventLogFile.holding(completedRun))
        fixture.runToEnd {
          writeStdout(fixture.output, "partial")
          exitedWithResult
        }
        fixture.outputWithoutSummaryLine shouldBe Seq(
          "[core.test]",
          "  Run 1:",
          "    [stdout] partial"
        )
      }
    }

    "the worker started on a future fails after it started" should {
      "attach only what it failed with to the module, naming the worker, and fail the consolidation" in {
        val fixture = new WorkerFixture()
        fixture.runToEnd(Future.failed(new IllegalStateException("claim folder missing")))
        fixture.outputWithoutSummaryLine shouldBe Seq(
          "[core.test]",
          "  *** MODULE ABORTED ***",
          "    Could not run worker 0 of fork group 1: java.lang.IllegalStateException: claim folder missing"
        )
        fixture.state.failed shouldBe true
      }
    }

    "the worker started on a future fails with an error, which Scala's Future boxes in an exception" should {
      "attach the error to the module, not the exception that boxes it" in {
        val fixture = new WorkerFixture()
        fixture.runToEnd(Future.failed(new NoSuchMethodError("runTestFuture")))
        fixture.outputWithoutSummaryLine should contain("    Could not run worker 0 of fork group 1: java.lang.NoSuchMethodError: runTestFuture")
      }
    }

    "the worker started no process, as where it found its fork group's queue empty" should {
      "add neither a run nor a failure" in {
        val fixture = new WorkerFixture()
        fixture.runToEnd(Future.successful(WorkerExit.NotStarted))
        fixture.runsAdded shouldBe 0
        fixture.state.failed shouldBe false
      }
    }

    Seq(
      "wrote its result" -> WorkerExit.WithResult,
      "ended without writing its result, as where its JVM died" -> WorkerExit.WithoutResult
    ).foreach { case (howTheProcessEnded, exit) =>
      s"the worker's process $howTheProcessEnded, before its run started" should {
        "attach a failure that names the worker and gives what its process wrote" in {
          val fixture = new WorkerFixture()
          fixture.runToEnd {
            writeStdout(fixture.output, "Unrecognized VM option 'Foo'\n")
            Future.successful(exit)
          }
          fixture.outputWithoutSummaryLine shouldBe Seq(
            "[core.test]",
            "  *** MODULE ABORTED ***",
            "    Worker 0 of fork group 1 ended before its run started",
            "    Unrecognized VM option 'Foo'"
          )
        }
      }
    }

    "its run reported that it completed, then its process ended without writing its result" should {
      "tell the run so, aborting it" in {
        val fixture = new WorkerFixture(InMemoryEventLogFile.holding(completedRun))
        fixture.runToEnd(Future.successful(WorkerExit.WithoutResult))
        fixture.outputWithoutSummaryLine shouldBe Seq(
          "[core.test]",
          "  Run 1:",
          "    *** RUN ABORTED ***"
        )
      }
    }

    "its run reported that it completed, then a line of its event log cannot be decoded, then its process ended without writing its result" should {
      "tell the run so, aborting it" in {
        val fixture = new WorkerFixture(InMemoryEventLogFile.holding(completedRunThenUndecodableLine))
        fixture.runToEnd(Future.successful(WorkerExit.WithoutResult))
        fixture.runOutcomes shouldBe Seq(Some(NodeResultState.Aborted(AbortCause.NoWorkerResult)))
      }
    }

    "its run reported that it completed, then Mill's future for the worker failed" should {
      "attach what it failed with to the run, and tell the run nothing of a result" in {
        val fixture = new WorkerFixture(InMemoryEventLogFile.holding(completedRun))
        fixture.runToEnd(Future.failed(new IllegalStateException("claim log unreadable")))
        fixture.outputWithoutSummaryLine shouldBe Seq(
          "[core.test]",
          "  Run 1:",
          "    *** RUN ABORTED ***",
          "      Could not run worker 0 of fork group 1: java.lang.IllegalStateException: claim log unreadable"
        )
        fixture.runOutcomes shouldBe Seq(Some(NodeResultState.Aborted(AbortCause.FailureAttached)))
      }
    }

    "the worker runs on a future" should {
      "read the event log the worker writes after it started, and add its run" in {
        val fixture = new WorkerFixture()
        val exit = Promise[WorkerExit]()
        val worker = fixture.start(exit.future)
        fixture.append(completedRun)
        exit.success(WorkerExit.WithResult)
        fixture.awaitExitAndRecordEnd(worker)
        fixture.endConsolidation()
        fixture.runsAdded shouldBe 1
        fixture.outputWithoutSummaryLine shouldBe Seq("[core.test]")
        fixture.state.failed shouldBe false
      }
    }

    "the worker started a process without starting its event log reader, as where it ran on the calling thread uncaptured" should {
      "read the worker's run once it has ended, and attach a failure naming the worker to the run" in {
        val fixture = new WorkerFixture(InMemoryEventLogFile.holding(completedRun))
        fixture.awaitExitAndRecordEnd(fixture.startWithoutMillStartingItsProcess(exitedWithResult))
        fixture.endConsolidation()
        fixture.runsAdded shouldBe 1
        fixture.outputWithoutSummaryLine shouldBe Seq(
          "[core.test]",
          "  Run 1:",
          "    *** RUN ABORTED ***",
          "      Worker 0 of fork group 1 ran outside scalatest/test's capture, so its output went to Mill's console"
        )
      }
    }

    "a worker started on a future failed, and its process goes on writing after the consolidation has ended" should {
      "drop that output, throwing nothing" in {
        val fixture = new WorkerFixture(InMemoryEventLogFile.holding(completedRun))
        fixture.runToEnd(Future.failed(new IllegalStateException("claim log unreadable")))
        noException should be thrownBy writeStdout(fixture.output, "late\n")
      }
    }
  }

  "Recording a worker's end" when {
    "the worker has not exited" should {
      "throw an error that names the worker" in {
        val worker = new WorkerFixture().startWithoutMillStartingItsProcess(unendingWorker)
        the[IllegalStateException] thrownBy worker.recordEnd() should have message "worker 0 of fork group 1 has not exited"
      }
    }

    "the worker has a run, and its process takes a test class after Mill's future for the worker failed" should {
      "assign that test class to the run" in {
        val fixture = new WorkerFixture(InMemoryEventLogFile.holding(completedRun))
        fixture.processHasExited = () => {
          fixture.testClassesTaken = () => Set(invoice)
          true
        }
        fixture.runToEnd(Future.failed(new IllegalStateException("claim log unreadable")))
        fixture.state.modules.flatMap(_.runs).map(_.ranNoneOfItsAssignedTestClasses) shouldBe Seq(true)
      }
    }

    Seq(
      "the worker's process ended before its run started" -> Future.successful(WorkerExit.WithoutResult),
      "the worker's launch failed before its run started" -> Future.failed(new IllegalStateException("claim folder missing"))
    ).foreach { case (whyTheWorkerHasNoRun, exit) =>
      whyTheWorkerHasNoRun should {
        "record the test classes that the worker took as assigned to a worker without a run" in {
          val fixture = new WorkerFixture()
          fixture.planTestClass(invoice)
          fixture.testClassesTaken = () => Set(invoice)
          fixture.awaitExitAndRecordEnd(fixture.start(exit))
          fixture.endWorkersAfterHalting()
          fixture.reasonsNotRun shouldBe Seq(NotRunReason.CouldNotStart)
        }
      }
    }

    "the worker did not start" should {
      "not assign any test class to the worker" in {
        val fixture = new WorkerFixture()
        fixture.planTestClass(invoice)
        fixture.testClassesTaken = () => Set(invoice)
        fixture.awaitExitAndRecordEnd(fixture.startWhenNotAllowed())
        fixture.endWorkersAfterHalting()
        fixture.reasonsNotRun shouldBe Seq(NotRunReason.HaltOnFailure)
      }
    }

    "the worker did not start, and its claims cannot be read" should {
      "not record that its test classes are unknown" in {
        val fixture = new WorkerFixture()
        fixture.planTestClass(invoice)
        fixture.testClassesTaken = () => throw new IllegalStateException("claim.log is locked")
        fixture.awaitExitAndRecordEnd(fixture.startWhenNotAllowed())
        fixture.endWorkersAfterHalting()
        fixture.moduleFailures shouldBe empty
      }
    }

    Seq(
      "has a run" -> InMemoryEventLogFile.holding(completedRun),
      "does not have a run" -> InMemoryEventLogFile()
    ).foreach { case (doesTheWorkerHaveARun, eventLogFile) =>
      s"the worker $doesTheWorkerHaveARun, and its claims cannot be read" should {
        "record that its test classes are unknown, naming the worker and giving the error" in {
          val fixture = new WorkerFixture(eventLogFile)
          fixture.planTestClass(invoice)
          fixture.testClassesTaken = () => throw new IllegalStateException("claim.log is locked")
          fixture.awaitExitAndRecordEnd(fixture.start(exitedWithResult))
          fixture.endWorkersAfterHalting()
          exactly(1, fixture.moduleFailures) should endWith("\nCould not read the claim files of worker 0 of fork group 1: java.lang.IllegalStateException: claim.log is locked")
        }
      }
    }

    "the worker has a run, and its claims cannot be read" should {
      "end the run" in {
        val fixture = new WorkerFixture(InMemoryEventLogFile.holding(completedRun))
        fixture.testClassesTaken = () => throw new IllegalStateException("claim.log is locked")
        fixture.awaitExitAndRecordEnd(fixture.start(exitedWithResult))
        fixture.state.modules.flatMap(_.runs).map(_.complete) shouldBe Seq(true)
      }
    }
  }

  "Starting a worker" when {
    "Mill has not yet started its process, as where the worker waits for a free job" should {
      "not start its event log reader" in {
        val fixture = new WorkerFixture()
        fixture.startWithoutMillStartingItsProcess(unendingWorker)
        fixture.readerThreads shouldBe 0
      }
    }

    "Mill goes on to start its process" should {
      "start its event log reader then, which adds the worker's run" in {
        val fixture = new WorkerFixture()
        val exit = Promise[WorkerExit]()
        val (worker, millStartsProcess) = fixture.startWithMillStartingItsProcessLater(exit.future)
        millStartsProcess()
        fixture.readerThreads shouldBe 1
        fixture.append(completedRun)
        exit.success(WorkerExit.WithResult)
        fixture.awaitExitAndRecordEnd(worker)
        fixture.runsAdded shouldBe 1
      }
    }

    "it is not allowed to start" should {
      "not start its event log reader, and not add a run or a failure" in {
        val fixture = new WorkerFixture(InMemoryEventLogFile.holding(completedRun))
        fixture.awaitExitAndRecordEnd(fixture.startWhenNotAllowed())
        fixture.runsAdded shouldBe 0
        fixture.state.failed shouldBe false
      }
    }

    "it finds its fork group's queue empty and ends at once" should {
      "stop its event log reader before the worker's end is recorded, and not add a run or a failure" in {
        val fixture = new WorkerFixture()
        val exit = Promise[WorkerExit]()
        val worker = fixture.start(exit.future)
        fixture.readerThreads shouldBe 1
        exit.success(WorkerExit.NotStarted)
        eventually(fixture.readerThreads shouldBe 0)
        fixture.awaitExitAndRecordEnd(worker)
        fixture.runsAdded shouldBe 0
        fixture.state.failed shouldBe false
      }
    }

    "its process ends before its run starts" should {
      "stop its event log reader before the worker's end is recorded" in {
        val fixture = new WorkerFixture()
        val exit = Promise[WorkerExit]()
        fixture.start(exit.future)
        exit.success(WorkerExit.WithResult)
        eventually(fixture.readerThreads shouldBe 0)
      }
    }

    "its launch throws after its process starts, as can happen when it runs on the calling thread" should {
      "stop its event log reader before the worker's end is recorded" in {
        val fixture = new WorkerFixture()
        fixture.start(throw new IllegalStateException("claim log unreadable"))
        eventually(fixture.readerThreads shouldBe 0)
      }
    }

    "it throws a fatal error while the run's process, named in its event log, has not exited" should {
      "rethrow it without waiting for that process to exit" in {
        val fixture = new WorkerFixture(InMemoryEventLogFile.holding(completedRun))
        fixture.processHasExited = () => false
        failAfter(patienceConfig.timeout) {
          a[StackOverflowError] should be thrownBy fixture.start(throw new StackOverflowError("worker"))
        }
        fixture.processHasExited = () => true
        fixture.awaitReaderEnd()
        fixture.runsAdded shouldBe 1
      }
    }

    "Mill starts its process after the worker's end has been recorded" should {
      "not start its event log reader" in {
        val fixture = new WorkerFixture(InMemoryEventLogFile.holding(completedRun))
        val (worker, millStartsProcess) = fixture.startWithMillStartingItsProcessLater(Future.failed(new IllegalStateException("claim log unreadable")))
        fixture.awaitExitAndRecordEnd(worker)
        millStartsProcess()
        fixture.awaitReaderEnd()
        fixture.runsAdded shouldBe 0
      }
    }

    "it ends without Mill having started its process" should {
      "not start its event log reader" in {
        val fixture = new WorkerFixture(InMemoryEventLogFile.holding(completedRun))
        fixture.awaitExitAndRecordEnd(fixture.startWithoutMillStartingItsProcess(Future.failed(new IllegalStateException("claim log unreadable"))))
        fixture.runsAdded shouldBe 0
      }
    }
  }
}
