package org.scalatest.mill

import java.nio.charset.StandardCharsets
import org.scalatest.Args
import org.scalatest.BeforeAndAfterEach
import org.scalatest.DoNotDiscover
import org.scalatest.Status
import org.scalatest.SucceededStatus
import org.scalatest.Suite
import org.scalatest.TestsBeforeNestedSuites
import org.scalatest.WrapWith
import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunnerArgument
import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.WorkerIndex
import org.scalatest.events.NodeExecution
import org.scalatest.events.TestClassName
import org.scalatest.events.TestEvent
import org.scalatest.events.TestEventLogDecoder
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should
import org.scalatest.mill.output.RunnerOutputCapture
import org.scalatest.mill.workers.ForkGroupLabel
import org.scalatest.mill.workers.ForkGroupWork
import org.scalatest.mill.workers.ScalaTestWorker
import org.scalatest.tools.Framework
import sbt.testing.Logger
import sbt.testing.NestedSuiteSelector
import sbt.testing.Selector
import sbt.testing.SubclassFingerprint
import sbt.testing.SuiteSelector
import sbt.testing.TaskDef

/** Each test runs the same suites in ScalaTest's own runner and in an in-memory test worker, and compares their event logs. */
final class InMemoryTestWorkerSpec extends AnyFreeSpec with should.Matchers {

  /**
   * The parts of an event log's event that the tests compare. They leave out, for example, times, which change from one
   * run to the next, and locations, which an in-memory test worker does not write.
   */
  private enum ComparableEvent {
    case RunStarted
    case ScalaTestEvent(execution: Option[NodeExecution], name: String, message: String, throwable: Option[Thrown])
    case Whole(event: TestEventLogEvent)
  }

  private final case class Thrown(className: String, message: Option[String])

  private val opens: TestName = TestName("opens the ledger")

  private val ledger: InMemoryTestClass =
    InMemoryTestClass(
      nameOf[LedgerSuite],
      tests = Seq(opens, TestName("closes the ledger")),
      scopes = Seq(TestScope("at the end of the year", Seq("archives the ledger"))),
      nestedSuites = Seq(NestedSuite(nameOf[LedgerAuditSuite].value, Seq("audits the ledger")))
    )

  private val lockedLedger: InMemoryTestClass = InMemoryTestClass(nameOf[LockedLedgerSuite], Seq(opens, TestName("closes the ledger")))

  private val statement: InMemoryTestClass = InMemoryTestClass(nameOf[StatementSuite], Seq(TestName("prints a statement")))

  private val unreadable: InMemoryTestClass = InMemoryTestClass(nameOf[UnreadableSuite], tests = Nil)

  private val wrappedLedger: InMemoryTestClass =
    InMemoryTestClass(nameOf[WrappedLedger], Seq(TestName("opens WrappedLedger")), wrapper = Some(nameOf[LedgerWrapper]))

  private def nameOf[C](using testClass: reflect.ClassTag[C]): TestClassName = TestClassName(testClass.runtimeClass.getName)

  /**
   * The event log of an in-memory test worker that starts the first test class, is stepped by `run`, and then runs to its
   * end.
   */
  private def logOfInMemoryWorker(haltsOnFailure: Boolean, testClasses: InMemoryTestClass*)(run: InMemoryTestWorker => Unit): Seq[ComparableEvent] =
    TemporaryFolder.within("in-memory-test-worker") { directory =>
      val module = SelectedModulesConsolidation.start(Nil).module(ModuleName("core.test"))
      val work = ForkGroupWork(ForkGroup.at(0), ForkGroupLabel.of(0, 1), os.sub, testClasses.map(_.name))
      var workers = Vector.empty[InMemoryTestWorker]
      new InMemoryWorkerProvider.Batch(
        directory,
        (id, workerDirectory, source) => {
          val testClassNamed = testClasses.map(testClass => testClass.name -> testClass).toMap
          workers :+= new InMemoryTestWorker(id, workerDirectory, source, testClassNamed, haltsOnFailure, new SteppedThreads, onExit = () => ())
          workers.last
        }
      ).workersFor(work)
      val worker = workers.head
      val output = new RunnerOutputCapture(StandardCharsets.UTF_8)
      val reader = worker.eventLog.reader(() => module.addRun(Some(Worker(ForkGroup.at(0), WorkerIndex(0)))), hasExited = () => worker.hasExited)
      ScalaTestWorker.start(module, worker.worker, reader, output, canStart = () => true)(requestStart =>
        worker.launch(directory / "event-log.jsonl", output, requestStart)
      )
      try {
        worker.start()
        worker.startNextTestClass()
        run(worker)
        worker.runToEnd()
        worker.eventLog.lines.map(comparable)
      } finally {
        if (!worker.hasExited) worker.exitNow()
      }
    }

  /** The event log of ScalaTest's own runner, run as a test worker on the test classes. */
  private def logOfRealWorker(haltsOnFailure: Boolean, testClasses: InMemoryTestClass*): Seq[ComparableEvent] =
    TemporaryFolder.within("real-test-worker") { directory =>
      val eventLogFile = directory / "event-log.jsonl"
      val framework = new Framework
      val arguments = RunnerArgument.forEventLogFile(eventLogFile.toNIO) ++ (if (haltsOnFailure) RunnerArgument.forHaltingOnFailure else Nil)
      val runner = framework.runner(arguments.toArray, Array.empty, getClass.getClassLoader)
      val fingerprint = framework.fingerprints.collectFirst { case suite: SubclassFingerprint => suite }.get
      testClasses.foreach { testClass =>
        val selectors = new SuiteSelector +: testClass.nestedSuites.map(suite => new NestedSuiteSelector(suite.className))
        // `@DoNotDiscover` keeps these suites out of the tests of this build. Only a suite that is given explicitly runs despite it.
        val task = new TaskDef(testClass.name.value, fingerprint, /* explicitlySpecified = */ true, selectors.toArray[Selector])
        runner.tasks(Array(task)).foreach(_.execute(_ => (), Array.empty[Logger]))
      }
      runner.done()
      os.read.lines(eventLogFile).map(comparable)
    }

  private def comparable(line: String): ComparableEvent =
    TestEventLogDecoder.decode(line) match {
      case _: TestEventLogEvent.RunStarted => ComparableEvent.RunStarted
      case TestEventLogEvent.ScalaTestEvent(execution, event) => comparable(execution, event)
      case other => ComparableEvent.Whole(other)
    }

  private def comparable(execution: Option[NodeExecution], event: TestEvent): ComparableEvent = {
    val (message, throwable) = event match {
      case failed: TestEvent.TestFailed => (failed.message, failed.throwable)
      case aborted: TestEvent.SuiteAborted => (aborted.message, aborted.throwable)
      case info: TestEvent.InfoMessage => (info.message, info.throwable)
      case _ => ("", None)
    }
    ComparableEvent.ScalaTestEvent(execution, event.productPrefix, message, throwable.map(thrown => Thrown(thrown.className, thrown.message)))
  }

  "An in-memory test worker writes the events that ScalaTest's own runner does" - {
    "where a test fails, and the worker halts on failure" in {
      logOfInMemoryWorker(haltsOnFailure = true, ledger, statement)(worker => worker.fail(worker.startNextTest())) shouldBe
        logOfRealWorker(haltsOnFailure = true, ledger, statement)
    }

    "where a test fails, and the worker does not halt on failure" in {
      logOfInMemoryWorker(haltsOnFailure = false, ledger, statement) { worker =>
        worker.fail(worker.startNextTest())
        worker.finishTestClass()
        worker.startNextTestClass()
        worker.completeTestClass()
      } shouldBe logOfRealWorker(haltsOnFailure = false, ledger, statement)
    }

    "where a test class aborts, and the worker halts on failure" in {
      logOfInMemoryWorker(haltsOnFailure = true, lockedLedger, statement) { worker =>
        worker.succeed(worker.startNextTest())
        worker.abortTestClass()
      } shouldBe logOfRealWorker(haltsOnFailure = true, lockedLedger, statement)
    }

    "where a test class ends without running its test, a test of the next class fails, and the worker halts on failure" in {
      logOfInMemoryWorker(haltsOnFailure = true, statement, ledger) { worker =>
        worker.completeTestClass()
        worker.startNextTestClass()
        worker.fail(worker.startNextTest())
      } shouldBe logOfRealWorker(haltsOnFailure = true, statement, ledger)
    }

    "where the worker halts on failure, and stops recording because the structure of a test class cannot be read" in {
      logOfInMemoryWorker(haltsOnFailure = true, statement, unreadable, ledger) { worker =>
        worker.completeTestClass()
        worker.stopRecording()
      } shouldBe logOfRealWorker(haltsOnFailure = true, statement, unreadable, ledger)
    }

    "where a wrapper suite runs a test class" in {
      logOfInMemoryWorker(haltsOnFailure = true, wrappedLedger)(_.finishTestClass()) shouldBe logOfRealWorker(haltsOnFailure = true, wrappedLedger)
    }
  }
}

@DoNotDiscover
private final class LedgerSuite extends AnyFunSpec with TestsBeforeNestedSuites {

  override def nestedSuites: IndexedSeq[Suite] = Vector(new LedgerAuditSuite)

  it("opens the ledger") { fail("opens the ledger failed") }

  it("closes the ledger") {}

  describe("at the end of the year") {
    it("archives the ledger") {}
  }
}

@DoNotDiscover
private final class LedgerAuditSuite extends AnyFunSpec {

  it("audits the ledger") {}
}

@DoNotDiscover
private final class LockedLedgerSuite extends AnyFunSpec with BeforeAndAfterEach {

  private var isOpen: Boolean = false

  override def beforeEach(): Unit = {
    if (isOpen) throw new IllegalStateException(s"${ getClass.getName } aborted")
    isOpen = true
  }

  it("opens the ledger") {}

  it("closes the ledger") {}
}

/** Ends without running its test. */
@DoNotDiscover
private final class StatementSuite extends AnyFunSpec {

  override protected def runTests(testName: Option[String], args: Args): Status = SucceededStatus

  it("prints a statement") {}
}

@DoNotDiscover
private final class UnreadableSuite extends AnyFunSpec {

  override def tags: Map[String, Set[String]] = throw new IllegalStateException("the tags cannot be read")
}

@DoNotDiscover
@WrapWith(classOf[LedgerWrapper])
private final class WrappedLedger

@DoNotDiscover
private final class LedgerWrapper(wrapped: Class[?]) extends AnyFunSpec {

  it(s"opens ${ wrapped.getSimpleName }") {}
}
