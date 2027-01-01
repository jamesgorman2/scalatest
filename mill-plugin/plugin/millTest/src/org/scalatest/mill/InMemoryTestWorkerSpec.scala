package org.scalatest.mill

import java.nio.charset.StandardCharsets
import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.WorkerIndex
import org.scalatest.consolidation.WorkerResultEntry
import org.scalatest.events.NodeExecution
import org.scalatest.events.TestEvent
import org.scalatest.events.TestEventLogDecoder
import org.scalatest.events.TestEventLogEvent
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.RunnableTestClasses.*
import org.scalatest.mill.output.RunnerOutputCapture
import org.scalatest.mill.workers.ForkGroupLabel
import org.scalatest.mill.workers.ForkGroupWork
import org.scalatest.mill.workers.ScalaTestWorker
import org.scalatest.mill.workers.WorkerExit
import scala.concurrent.Await
import scala.concurrent.Future
import scala.concurrent.Promise
import scala.concurrent.duration.DurationInt

final class InMemoryTestWorkerSpec extends AnyFreeSpec with should.Matchers {

  /**
   * The parts of an event that the tests compare. They do not include times, which change with each run, or locations, which
   * an in-memory test worker does not write.
   */
  private enum ComparableEvent {
    case RunStarted
    case ScalaTestEvent(execution: Option[NodeExecution], name: String, message: String, throwable: Option[Thrown])
    case EntireEvent(event: TestEventLogEvent)
  }

  private final case class Thrown(className: String, message: Option[String])

  private final case class EndedWorker(eventLog: Seq[String], exit: Future[WorkerExit])

  private def inMemoryWorkerLog(haltOnFailure: Boolean, testClasses: InMemoryTestClass*)(steps: InMemoryTestWorker => Unit): Seq[ComparableEvent] =
    runInMemoryWorker(haltOnFailure, testClasses*)(steps).eventLog.map(comparable)

  private def inMemoryWorkerResult(testClasses: InMemoryTestClass*)(steps: InMemoryTestWorker => Unit): Vector[WorkerResultEntry] =
    Await.result(runInMemoryWorker(haltOnFailure = false, testClasses*)(steps).exit, 5.seconds).result.getOrElse(fail("the worker did not write its result"))

  private def runInMemoryWorker(haltOnFailure: Boolean, testClasses: InMemoryTestClass*)(steps: InMemoryTestWorker => Unit): EndedWorker =
    TemporaryFolder.within("in-memory-test-worker") { directory =>
      val module = SelectedModulesConsolidation.start(Nil).module(ModuleName("core.test"))
      val work = ForkGroupWork(ForkGroup.at(0), ForkGroupLabel.of(0, 1), os.sub, testClasses.map(_.name))
      var workers = Vector.empty[InMemoryTestWorker]
      new InMemoryWorkerProvider.Batch(
        directory,
        (id, workerDirectory, source) => {
          val testClassNamed = testClasses.map(testClass => testClass.name -> testClass).toMap
          workers :+= new InMemoryTestWorker(id, workerDirectory, source, testClassNamed, haltOnFailure, new InMemoryBuildThreads, onExit = () => ())
          workers.last
        }
      ).workersFor(work)
      val worker = workers.head
      val output = new RunnerOutputCapture(StandardCharsets.UTF_8)
      val reader = worker.eventLog.newReader(() => module.addRun(Some(Worker(ForkGroup.at(0), WorkerIndex(0)))), hasExited = () => worker.hasExited)
      val exit = Promise[WorkerExit]()
      ScalaTestWorker.start(module, worker.worker, reader, output, () => worker.assignedTestClasses, canStart = () => true) { requestStart =>
        val launched = worker.launch(directory / "event-log.jsonl", output, requestStart)
        exit.completeWith(launched)
        launched
      }
      try {
        worker.start()
        worker.startNextTestClass()
        steps(worker)
        worker.runToEnd()
        EndedWorker(worker.eventLog.lines, exit.future)
      } finally {
        if (!worker.hasExited) worker.exitNow()
      }
    }

  private def realWorkerLog(haltOnFailure: Boolean, testClasses: InMemoryTestClass*): Seq[ComparableEvent] =
    FrameworkRun.of(haltOnFailure, testClasses*).eventLog.map(comparable)

  private def realWorkerResult(testClasses: InMemoryTestClass*): Vector[WorkerResultEntry] =
    FrameworkRun.of(haltOnFailure = false, testClasses*).workerResult

  private def comparable(line: String): ComparableEvent =
    TestEventLogDecoder.decode(line) match {
      case _: TestEventLogEvent.RunStarted => ComparableEvent.RunStarted
      case TestEventLogEvent.ScalaTestEvent(execution, event) => comparable(execution, event)
      case other => ComparableEvent.EntireEvent(other)
    }

  private def comparable(execution: Option[NodeExecution], event: TestEvent): ComparableEvent = {
    val (message, throwable) = event match {
      case failed: TestEvent.TestFailed => (failed.message, failed.throwable)
      case canceled: TestEvent.TestCanceled => (canceled.message, canceled.throwable)
      case aborted: TestEvent.SuiteAborted => (aborted.message, aborted.throwable)
      case info: TestEvent.InfoMessage => (info.message, info.throwable)
      case _ => ("", None)
    }
    ComparableEvent.ScalaTestEvent(execution, event.productPrefix, message, throwable.map(thrown => Thrown(thrown.className, thrown.message)))
  }

  "An in-memory test worker writes the same events as ScalaTest's own runner" - {
    "if a test fails and the worker halts on failure" in {
      inMemoryWorkerLog(haltOnFailure = true, ledger, statement)(worker => worker.fail(worker.startNextTest())) shouldBe
        realWorkerLog(haltOnFailure = true, ledger, statement)
    }

    "if a test fails and the worker does not halt on failure" in {
      inMemoryWorkerLog(haltOnFailure = false, ledger, statement) { worker =>
        worker.fail(worker.startNextTest())
        worker.finishTestClass()
        worker.startNextTestClass()
        worker.completeTestClass()
      } shouldBe realWorkerLog(haltOnFailure = false, ledger, statement)
    }

    "if a test is canceled, the next test is ignored, and the worker does not halt on failure" in {
      inMemoryWorkerLog(haltOnFailure = false, canceledAndIgnoredLedger, statement) { worker =>
        worker.cancel(worker.startNextTest())
        worker.finishTestClass()
        worker.startNextTestClass()
        worker.completeTestClass()
      } shouldBe realWorkerLog(haltOnFailure = false, canceledAndIgnoredLedger, statement)
    }

    "if a test is canceled and the worker halts on failure" in {
      inMemoryWorkerLog(haltOnFailure = true, canceledAndIgnoredLedger, statement)(worker => worker.cancel(worker.startNextTest())) shouldBe
        realWorkerLog(haltOnFailure = true, canceledAndIgnoredLedger, statement)
    }

    "if a nested suite starts in a step of its own" in {
      inMemoryWorkerLog(haltOnFailure = false, ledger) { worker =>
        worker.fail(worker.startNextTest())
        worker.startNextNestedSuite()
      } shouldBe realWorkerLog(haltOnFailure = false, ledger)
    }

    "if the run stops before the first test of a nested suite starts" in {
      inMemoryWorkerLog(haltOnFailure = false, stoppingInNestedSuite, statement) { worker =>
        worker.startNextNestedSuite()
        worker.requestStop()
      } shouldBe realWorkerLog(haltOnFailure = false, stoppingInNestedSuite, statement)
    }

    "if a test class aborts and the worker halts on failure" in {
      inMemoryWorkerLog(haltOnFailure = true, lockedLedger, statement) { worker =>
        worker.succeed(worker.startNextTest())
        worker.abortTestClass()
      } shouldBe realWorkerLog(haltOnFailure = true, lockedLedger, statement)
    }

    "if a test class ends without running its test, a test of the next class fails, and the worker halts on failure" in {
      inMemoryWorkerLog(haltOnFailure = true, statement, ledger) { worker =>
        worker.completeTestClass()
        worker.startNextTestClass()
        worker.fail(worker.startNextTest())
      } shouldBe realWorkerLog(haltOnFailure = true, statement, ledger)
    }

    "if the worker halts on failure, and stops recording because it cannot read the structure of a test class" in {
      inMemoryWorkerLog(haltOnFailure = true, statement, unreadable, ledger) { worker =>
        worker.completeTestClass()
        worker.reportStartOnNextTestClass()
        worker.stopRecording()
      } shouldBe realWorkerLog(haltOnFailure = true, statement, unreadable, ledger)
    }

    "if a test fails, the next test class has the annotation `DoNotDiscover`, and the worker halts on failure" in {
      val undiscoverable = statement.copy(isDiscoverable = false)
      inMemoryWorkerLog(haltOnFailure = true, ledger, undiscoverable)(worker => worker.fail(worker.startNextTest())) shouldBe
        realWorkerLog(haltOnFailure = true, ledger, undiscoverable)
    }

    "if a test stops the run without a failure, even if the worker halts on failure" in {
      inMemoryWorkerLog(haltOnFailure = true, stopping, statement) { worker =>
        worker.startNextTest()
        worker.requestStop()
      } shouldBe realWorkerLog(haltOnFailure = true, stopping, statement)
    }

    "if a wrapper suite runs a test class" in {
      inMemoryWorkerLog(haltOnFailure = true, wrappedLedger)(_.finishTestClass()) shouldBe realWorkerLog(haltOnFailure = true, wrappedLedger)
    }
  }

  "An in-memory test worker gives Mill the same result as a worker that uses ScalaTest's own runner" - {
    "if a test fails, and the tests of a scope and a nested suite succeed" in {
      inMemoryWorkerResult(ledger)(worker => worker.fail(worker.startNextTest())) shouldBe realWorkerResult(ledger)
    }

    "if a test is canceled and the next test is ignored" in {
      inMemoryWorkerResult(canceledAndIgnoredLedger)(worker => worker.cancel(worker.startNextTest())) shouldBe realWorkerResult(canceledAndIgnoredLedger)
    }

    "if a test class aborts" in {
      inMemoryWorkerResult(lockedLedger) { worker =>
        worker.succeed(worker.startNextTest())
        worker.abortTestClass()
      } shouldBe realWorkerResult(lockedLedger)
    }

    "if a wrapper suite runs a test class" in {
      inMemoryWorkerResult(wrappedLedger)(_.finishTestClass()) shouldBe realWorkerResult(wrappedLedger)
    }

    "if a test class runs after the worker stops recording" in {
      inMemoryWorkerResult(statement, unreadable, ledger) { worker =>
        worker.completeTestClass()
        worker.reportStartOnNextTestClass()
        worker.stopRecording()
        worker.startNextTestClass()
        worker.fail(worker.startNextTest())
      } shouldBe realWorkerResult(statement, unreadable, ledger)
    }
  }
}
