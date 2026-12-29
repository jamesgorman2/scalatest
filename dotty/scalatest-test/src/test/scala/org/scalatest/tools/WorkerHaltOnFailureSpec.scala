package org.scalatest.tools

import java.util.concurrent.TimeUnit
import org.scalatest.Args
import org.scalatest.Assertion
import org.scalatest.Assertions
import org.scalatest.DoNotDiscover
import org.scalatest.GivenWhenThen
import org.scalatest.ParallelTestExecution
import org.scalatest.Status
import org.scalatest.Suite
import org.scalatest.concurrent.Signaler
import org.scalatest.concurrent.ThreadSignaler
import org.scalatest.concurrent.TimeLimits.failAfter
import org.scalatest.events.NodePlace
import org.scalatest.events.StructureNode
import org.scalatest.events.SuiteId
import org.scalatest.events.TestEvent
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.funsuite.AsyncFunSuite
import org.scalatest.matchers.should.Matchers
import org.scalatest.time.Seconds
import org.scalatest.time.Span
import sbt.testing.Runner as SbtRunner
import scala.concurrent.Await
import scala.concurrent.ExecutionContext
import scala.concurrent.Promise
import scala.concurrent.duration.Duration

final class WorkerHaltOnFailureSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with Matchers with TestEventLogRuns {

  import WorkerHaltOnFailureSpec.*

  private final case class WorkerRun(eventLog: Vector[TestEventLogEvent]) {

    def hasStartedTest(testName: String): Boolean =
      placesOfEvents { case _: TestEvent.TestStarting => true }.contains(placeOfTest(testName))

    def hasFinishedTest(testName: String): Boolean =
      placesOfEvents { case _: TestEvent.TestSucceeded => true }.contains(placeOfTest(testName))

    def hasStartedTestClass(testClass: Class[? <: Suite]): Boolean =
      placesOfEvents { case _: TestEvent.SuiteStarting => true }.contains(NodePlace.Suite(SuiteId(testClass.getName), 0))

    private def placeOfTest(testName: String): NodePlace = {
      val place = NodePlace.Test(TestName(testName))
      if (!nodes.exists(_.id.places.last == place)) {
        fail(s"no test class of the run has the test $testName")
      }
      place
    }

    private def nodes: Vector[StructureNode] = eventLog.collect { case TestEventLogEvent.Structure(nodes) => nodes }.flatten

    private def placesOfEvents(isIncluded: PartialFunction[TestEvent, Boolean]): Vector[NodePlace] =
      eventLog.collect { case TestEventLogEvent.ScalaTestEvent(Some(execution), event) if isIncluded.isDefinedAt(event) => execution.node.places.last }
  }

  private val haltOnFailureArguments = Seq("--worker-halt-on-failure")
  private val noArguments = Seq.empty[String]
  private val oneThreadArguments = Seq("-P1")

  private given interruptingSignaler: Signaler = ThreadSignaler

  // Mill calls the runner's `tasks` once for each test class if it takes the test classes from a queue. If it has a list of
  // all the test classes, it calls `tasks` once.
  private val receivesOneClassAtATime: (SbtRunner, Seq[String]) => Unit =
    (runner, testClassNames) => testClassNames.foreach(execute(runner, _, new RecordingLogger))
  private val receivesAllClassesAtOnce: (SbtRunner, Seq[String]) => Unit = (runner, testClassNames) => executeInOrder(runner, testClassNames)

  private def workerRunOf(testClasses: Class[? <: Suite]*)(
    arguments: Seq[String] = haltOnFailureArguments,
    executeTestClasses: (SbtRunner, Seq[String]) => Unit = receivesOneClassAtATime
  ): WorkerRun =
    failAfter(Span(runTimeLimitSeconds, Seconds)) {
      WorkerRun(eventLogOfFrameworkRun(arguments)(executeTestClasses(_, testClasses.map(_.getName))))
    }

  private def givenClosesTheLedgerHasNotStarted(step: String => Unit): Unit =
    step("the test `closes the ledger` of `core.LedgerSpec` has not started")

  private def thenClosesTheLedgerShouldNotStart(run: WorkerRun): Unit = {
    Then("`closes the ledger` should not start")
    run.hasStartedTest(closesTheLedger) shouldBe false
  }

  private def thenClosesTheLedgerShouldStart(run: WorkerRun): Unit = {
    Then("`closes the ledger` should start")
    run.hasStartedTest(closesTheLedger) shouldBe true
  }

  private def thenStatementSpecShouldNotStart(run: WorkerRun): Unit = {
    Then("`core.StatementSpec` should not start")
    run.hasStartedTestClass(classOf[StatementSpec]) shouldBe false
  }

  Feature("A test worker in which a test class fails") {

    Rule("When `scalatest/test` halts on failure, a test worker does not start anything else after one of its test classes fails") {

      def givenTheBackground(): Unit = {
        Given("Priya is running `scalatest/test` on `core.test`, halting on failure")
        And("`core.test` is running the test class `core.LedgerSpec`")
      }

      Seq(
        "a test of `core.LedgerSpec` fails" -> classOf[FailingTestLedgerSpec],
        "a test of `core.LedgerSpec` is canceled" -> classOf[CanceledTestLedgerSpec],
        "a suite nested in `core.LedgerSpec` aborts" -> classOf[AbortingNestedSuiteLedgerSpec]
      ).foreach { (failure, ledgerSpec) =>
        Scenario(s"A test class does not start any more tests after it fails: $failure") {
          givenTheBackground()
          givenClosesTheLedgerHasNotStarted(Given(_))

          When(failure)
          val run = workerRunOf(ledgerSpec)()

          thenClosesTheLedgerShouldNotStart(run)
        }
      }

      Scenario("A test class starts its remaining tests after a pending test") {
        givenTheBackground()
        givenClosesTheLedgerHasNotStarted(Given(_))

        When("a test of `core.LedgerSpec` is reported as pending")
        val run = workerRunOf(classOf[PendingTestLedgerSpec])()

        thenClosesTheLedgerShouldStart(run)
      }

      Seq(
        "its tests" -> classOf[ParallelTestsLedgerSpec],
        "asynchronous tests" -> classOf[ParallelAsynchronousTestsLedgerSpec]
      ).foreach { (tests, ledgerSpec) =>
        Scenario(s"A running test finishes even if its test class fails: it runs $tests in parallel") {
          givenTheBackground()
          Given(s"`core.LedgerSpec` runs $tests in parallel")
          And("the test `reads the ledger` of `core.LedgerSpec` is running")

          When("another test of `core.LedgerSpec` fails")
          val run = workerRunOf(ledgerSpec)()

          Then("`reads the ledger` should finish")
          run.hasFinishedTest(readsTheLedger) shouldBe true
        }
      }

      Scenario("A test that is waiting for a thread does not start after its test class fails") {
        givenTheBackground()
        Given("`core.LedgerSpec` runs its tests in parallel")
        And("the test `closes the ledger` of `core.LedgerSpec` is waiting for a thread")

        When("another test of `core.LedgerSpec` fails")
        val run = workerRunOf(classOf[TestWaitingForAThreadLedgerSpec])(arguments = haltOnFailureArguments ++ oneThreadArguments)

        thenClosesTheLedgerShouldNotStart(run)
      }

      Seq(
        "takes its test classes one at a time" -> receivesOneClassAtATime,
        "received all its test classes at once" -> receivesAllClassesAtOnce
      ).foreach { (howItGetsItsTestClasses, executeTestClasses) =>
        Scenario(s"A test worker does not start another test class after one fails: it $howItGetsItsTestClasses") {
          givenTheBackground()
          Given(s"the test worker that is running `core.LedgerSpec` $howItGetsItsTestClasses")
          And("`core.StatementSpec` is the next test class of that test worker")

          When("a test of `core.LedgerSpec` fails")
          val run = workerRunOf(classOf[FailingTestLedgerSpec], classOf[StatementSpec])(executeTestClasses = executeTestClasses)

          thenStatementSpecShouldNotStart(run)
        }
      }

      Scenario("A test worker does not start another test class after one aborts") {
        givenTheBackground()
        Given("`core.StatementSpec` is the next test class of the test worker that is running `core.LedgerSpec`")

        When("`core.LedgerSpec` aborts")
        val run = workerRunOf(classOf[AbortingLedgerSpec], classOf[StatementSpec])()

        thenStatementSpecShouldNotStart(run)
      }
    }

    Rule("When `scalatest/test` does not halt on failure, a failed test class continues") {

      Scenario("When `scalatest/test` does not halt on failure, a test class starts its remaining tests after a test fails") {
        Given("Priya is running `scalatest/test` on `core.test` without halting on failure")
        givenClosesTheLedgerHasNotStarted(And(_))

        When("another test of `core.LedgerSpec` fails")
        val run = workerRunOf(classOf[FailingTestLedgerSpec])(arguments = noArguments)

        thenClosesTheLedgerShouldStart(run)
      }
    }
  }
}

private[tools] object WorkerHaltOnFailureSpec {

  val opensTheLedger: String = "opens the ledger"
  val readsTheLedger: String = "reads the ledger"
  val closesTheLedger: String = "closes the ledger"

  private val signalTimeLimit = Duration(30, TimeUnit.SECONDS)

  // Shared by the suite instance that the run constructs and the new instance that runs each test.
  final class LedgerSignals {
    val testsAreDistributed: Promise[Unit] = Promise()
    val readsTheLedgerIsRunning: Promise[Unit] = Promise()
    val opensTheLedgerHasFailed: Promise[Unit] = Promise()
  }

  trait SignalsProgress extends ParallelTestExecution { this: Suite =>

    protected def signals: LedgerSignals

    protected def waitFor(signal: Promise[Unit]): Unit = Await.result(signal.future, signalTimeLimit)

    abstract override def run(testName: Option[String], args: Args): Status = {
      val status = super.run(testName, args)
      testName match {
        case None => signals.testsAreDistributed.success(())
        case Some(`opensTheLedger`) => status.whenCompleted(_ => signals.opensTheLedgerHasFailed.success(()))
        case Some(_) => ()
      }
      status
    }
  }

  sealed abstract class LedgerSpec(resultOfOpeningTheLedger: => Assertion) extends AnyFunSuite {

    test(opensTheLedger)(resultOfOpeningTheLedger)

    test(closesTheLedger)(succeed)
  }

  trait Aborts extends Suite {

    override def run(testName: Option[String], args: Args): Status = throw new IllegalStateException("the ledger is locked")
  }

  @DoNotDiscover
  final class FailingTestLedgerSpec extends LedgerSpec(Assertions.fail("the ledger does not balance"))

  @DoNotDiscover
  final class CanceledTestLedgerSpec extends LedgerSpec(Assertions.cancel("the ledger is not available"))

  @DoNotDiscover
  final class PendingTestLedgerSpec extends LedgerSpec(Assertions.pending)

  @DoNotDiscover
  final class AbortingNestedSuiteLedgerSpec extends LedgerSpec(Assertions.succeed) {

    override def nestedSuites: Vector[Suite] = Vector(new LedgerAuditSpec)
  }

  @DoNotDiscover
  final class AbortingLedgerSpec extends LedgerSpec(Assertions.succeed) with Aborts

  @DoNotDiscover
  final class ParallelTestsLedgerSpec(protected val signals: LedgerSignals) extends AnyFunSuite with SignalsProgress {

    def this() = this(new LedgerSignals)

    override def newInstance: ParallelTestsLedgerSpec = new ParallelTestsLedgerSpec(signals)

    test(opensTheLedger) {
      waitFor(signals.readsTheLedgerIsRunning)
      fail("the ledger does not balance")
    }

    test(readsTheLedger) {
      signals.readsTheLedgerIsRunning.success(())
      waitFor(signals.opensTheLedgerHasFailed)
      succeed
    }
  }

  @DoNotDiscover
  final class ParallelAsynchronousTestsLedgerSpec(protected val signals: LedgerSignals) extends AsyncFunSuite with SignalsProgress {

    def this() = this(new LedgerSignals)

    implicit override def executionContext: ExecutionContext = ExecutionContext.global

    override def newInstance: ParallelAsynchronousTestsLedgerSpec = new ParallelAsynchronousTestsLedgerSpec(signals)

    test(opensTheLedger) {
      signals.readsTheLedgerIsRunning.future.map(_ => fail("the ledger does not balance"))
    }

    test(readsTheLedger) {
      signals.readsTheLedgerIsRunning.success(())
      signals.opensTheLedgerHasFailed.future.map(_ => succeed)
    }
  }

  @DoNotDiscover
  final class TestWaitingForAThreadLedgerSpec(protected val signals: LedgerSignals) extends AnyFunSuite with SignalsProgress {

    def this() = this(new LedgerSignals)

    override def newInstance: TestWaitingForAThreadLedgerSpec = new TestWaitingForAThreadLedgerSpec(signals)

    test(opensTheLedger) {
      waitFor(signals.testsAreDistributed)
      fail("the ledger does not balance")
    }

    test(closesTheLedger)(succeed)
  }

  @DoNotDiscover
  final class LedgerAuditSpec extends AnyFunSuite with Aborts

  @DoNotDiscover
  final class StatementSpec extends AnyFunSuite {

    test("prints a statement")(succeed)
  }
}
