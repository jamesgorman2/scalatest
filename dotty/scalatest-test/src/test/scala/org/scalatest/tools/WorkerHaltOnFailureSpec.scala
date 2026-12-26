package org.scalatest.tools

import org.scalatest.Args
import org.scalatest.Assertion
import org.scalatest.Assertions
import org.scalatest.DoNotDiscover
import org.scalatest.GivenWhenThen
import org.scalatest.Status
import org.scalatest.Suite
import org.scalatest.events.NodePlace
import org.scalatest.events.StructureNode
import org.scalatest.events.SuiteId
import org.scalatest.events.TestEvent
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers
import sbt.testing.Runner as SbtRunner

final class WorkerHaltOnFailureSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with Matchers with TestEventLogRuns {

  import WorkerHaltOnFailureSpec.*

  private final case class WorkerRun(eventLog: Vector[TestEventLogEvent]) {

    def startedTest(testName: String): Boolean = {
      val place = NodePlace.Test(TestName(testName))
      if (!nodes.exists(_.id.places.last == place)) {
        fail(s"no test class of the run has the test $testName")
      }
      placesReporting { case _: TestEvent.TestStarting => true }.contains(place)
    }

    def startedTestClass(testClass: Class[? <: Suite]): Boolean =
      placesReporting { case _: TestEvent.SuiteStarting => true }.contains(NodePlace.Suite(SuiteId(testClass.getName), 0))

    private def nodes: Vector[StructureNode] = eventLog.collect { case TestEventLogEvent.Structure(nodes) => nodes }.flatten

    private def placesReporting(isReported: PartialFunction[TestEvent, Boolean]): Vector[NodePlace] =
      eventLog.collect { case TestEventLogEvent.ScalaTestEvent(Some(execution), event) if isReported.isDefinedAt(event) => execution.node.places.last }
  }

  private val haltingOnFailure = Seq("--worker-halt-on-failure")
  private val notHaltingOnFailure = Seq.empty[String]

  // Mill calls the runner's `tasks` once for each test class it takes from a queue, and once for a whole list of them.
  private val takesOneAtATime: (SbtRunner, Seq[String]) => Unit =
    (runner, testClassNames) => testClassNames.foreach(execute(runner, _, new RecordingLogger))
  private val givenAllAtOnce: (SbtRunner, Seq[String]) => Unit = (runner, testClassNames) => executeInOrder(runner, testClassNames)

  private def workerRunOf(testClasses: Class[? <: Suite]*)(
    arguments: Seq[String] = haltingOnFailure,
    executeTestClasses: (SbtRunner, Seq[String]) => Unit = takesOneAtATime
  ): WorkerRun =
    WorkerRun(eventLogOfFrameworkRun(arguments)(executeTestClasses(_, testClasses.map(_.getName))))

  private def givenClosesTheLedgerHasNotStarted(step: String => Unit): Unit =
    step("the test `closes the ledger` of `core.LedgerSpec` has not started")

  private def thenClosesTheLedgerShouldNotStart(run: WorkerRun): Unit = {
    Then("`closes the ledger` should not start")
    run.startedTest(closesTheLedger) shouldBe false
  }

  private def thenClosesTheLedgerShouldStart(run: WorkerRun): Unit = {
    Then("`closes the ledger` should start")
    run.startedTest(closesTheLedger) shouldBe true
  }

  private def thenStatementSpecShouldNotStart(run: WorkerRun): Unit = {
    Then("`core.StatementSpec` should not start")
    run.startedTestClass(classOf[StatementSpec]) shouldBe false
  }

  Feature("A test worker in which a test class fails") {

    Rule("Halting on failure, a test worker in which a test class has failed starts nothing more") {

      def givenTheBackground(): Unit = {
        Given("Priya is running `scalatest/test` on `core.test`, halting on failure")
        And("`core.test` is running the test class `core.LedgerSpec`")
      }

      Seq(
        "a test of `core.LedgerSpec` fails" -> classOf[LedgerSpecWhoseTestFails],
        "a test of `core.LedgerSpec` is canceled" -> classOf[LedgerSpecWhoseTestIsCanceled],
        "a suite nested in `core.LedgerSpec` aborts" -> classOf[LedgerSpecWhoseNestedSuiteAborts]
      ).foreach { (failure, ledgerSpec) =>
        Scenario(s"A test class that has failed starts no further tests: $failure") {
          givenTheBackground()
          givenClosesTheLedgerHasNotStarted(Given(_))

          When(failure)
          val run = workerRunOf(ledgerSpec)()

          thenClosesTheLedgerShouldNotStart(run)
        }
      }

      Scenario("A pending test lets its test class start further tests") {
        givenTheBackground()
        givenClosesTheLedgerHasNotStarted(Given(_))

        When("a test of `core.LedgerSpec` is reported as pending")
        val run = workerRunOf(classOf[LedgerSpecWhoseTestIsPending])()

        thenClosesTheLedgerShouldStart(run)
      }

      Seq(
        "takes its test classes one at a time" -> takesOneAtATime,
        "was given all its test classes at once" -> givenAllAtOnce
      ).foreach { (howItGetsItsTestClasses, executeTestClasses) =>
        Scenario(s"A test worker in which a test class has failed starts no other test class: it $howItGetsItsTestClasses") {
          givenTheBackground()
          Given(s"the test worker that is running `core.LedgerSpec` $howItGetsItsTestClasses")
          And("`core.StatementSpec` is the next test class of that test worker")

          When("a test of `core.LedgerSpec` fails")
          val run = workerRunOf(classOf[LedgerSpecWhoseTestFails], classOf[StatementSpec])(executeTestClasses = executeTestClasses)

          thenStatementSpecShouldNotStart(run)
        }
      }

      Scenario("A test worker in which a test class has aborted starts no other test class") {
        givenTheBackground()
        Given("`core.StatementSpec` is the next test class of the test worker that is running `core.LedgerSpec`")

        When("`core.LedgerSpec` aborts")
        val run = workerRunOf(classOf[LedgerSpecThatAborts], classOf[StatementSpec])()

        thenStatementSpecShouldNotStart(run)
      }
    }

    Rule("Not halting on failure, a test class that has failed runs its remaining tests") {

      Scenario("Not halting on failure, a failed test lets its test class start further tests") {
        Given("Priya is running `scalatest/test` on `core.test` without halting on failure")
        givenClosesTheLedgerHasNotStarted(And(_))

        When("another test of `core.LedgerSpec` fails")
        val run = workerRunOf(classOf[LedgerSpecWhoseTestFails])(arguments = notHaltingOnFailure)

        thenClosesTheLedgerShouldStart(run)
      }
    }
  }
}

private[tools] object WorkerHaltOnFailureSpec {

  val closesTheLedger: String = "closes the ledger"

  sealed abstract class LedgerSpec(opensTheLedger: => Assertion) extends AnyFunSuite {

    test("opens the ledger")(opensTheLedger)

    test(closesTheLedger)(succeed)
  }

  trait Aborts extends Suite {

    override def run(testName: Option[String], args: Args): Status = throw new IllegalStateException("the ledger is locked")
  }

  @DoNotDiscover
  final class LedgerSpecWhoseTestFails extends LedgerSpec(Assertions.fail("the ledger does not balance"))

  @DoNotDiscover
  final class LedgerSpecWhoseTestIsCanceled extends LedgerSpec(Assertions.cancel("the ledger is not available"))

  @DoNotDiscover
  final class LedgerSpecWhoseTestIsPending extends LedgerSpec(Assertions.pending)

  @DoNotDiscover
  final class LedgerSpecWhoseNestedSuiteAborts extends LedgerSpec(Assertions.succeed) {

    override def nestedSuites: Vector[Suite] = Vector(new LedgerAuditSpec)
  }

  @DoNotDiscover
  final class LedgerSpecThatAborts extends LedgerSpec(Assertions.succeed) with Aborts

  @DoNotDiscover
  final class LedgerAuditSpec extends AnyFunSuite with Aborts

  @DoNotDiscover
  final class StatementSpec extends AnyFunSuite {

    test("prints a statement")(succeed)
  }
}
