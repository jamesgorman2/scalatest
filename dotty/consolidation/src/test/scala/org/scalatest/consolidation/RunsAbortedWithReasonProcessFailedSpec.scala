package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class RunsAbortedWithReasonProcessFailedSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with EmittedRuns {

  private val stackSpecWithPops: String =
    """
    run started
    structure
      suite "StackSpec", class "samples.StackSpec"
        test "pops", label "- pops"
    suite "StackSpec": SuiteStarting
    """

  private val startedPops: String = """test "pops": TestStarting"""

  private def runAfterTheEventStreamOf(eventLogParts: String*): ConsolidatedRun =
    theRunAfter(_.addRunOf(eventLogParts.map(TestRunPart.Events(_))*))

  private def theRunAfter(addRun: Consolidation => Unit): ConsolidatedRun = {
    val consolidation = started()
    When("the run's event stream ends")
    addRun(consolidation)
    consolidation.rootAfterEndingInto().coreTest.runs match {
      case Vector(run) => run
      case runs => fail(s"expected one run, but the module holds ${runs.size}")
    }
  }

  private def shouldBeAbortedWithReasonProcessFailed(run: ConsolidatedRun): Unit = {
    Then("the run should be aborted with reason process failed")
    (run.outcome, run.reason) shouldBe ((Some(NodeOutcome.Aborted), Some(RunAbortReason.ProcessFailed)))
  }

  Feature("Runs aborted with reason process failed") {
    info("A suite, scope or test ran where an event that ScalaTest sends reports it or a node below it. A node's closing event is the event that reports how that node ended.")

    info("Rule: A run that does not finish is aborted with reason process failed")

    Scenario("A run that does not finish is aborted with reason process failed") {
      Given("the event stream of the run of `core.test` does not record how the run ended")

      val run = runAfterTheEventStreamOf("run started")

      shouldBeAbortedWithReasonProcessFailed(run)
    }

    info(
      "Rule: A run that reported that it completed is aborted with reason process failed where a suite, scope or test that ran in it, other than a pseudo-suite, has no closing event"
    )
    info("A run that reported that it aborted or stopped keeps that outcome, whether or not a suite, scope or test that ran in it has no closing event.")

    Scenario("A run that reported that it completed while a started test has no closing event is aborted with reason process failed") {
      Given("the run of `core.test` reported that it completed")
      val completed = Vector("""suite "StackSpec": SuiteCompleted""", "run ended completed")
      And("test `pops` started in that run")
      And("test `pops` has no closing event")

      val run = runAfterTheEventStreamOf((stackSpecWithPops +: startedPops +: completed)*)

      shouldBeAbortedWithReasonProcessFailed(run)
    }

    Scenario("A run that reported that it completed while only a pseudo-suite has no closing event is not aborted") {
      Given("the run of `core.test` reported that it completed")
      And("each test of suite `StackSpec` ran in a per-test instance that `OneInstancePerTest` created and that has no closing event")
      And("suite `StackSpec` completed")
      val eventLog = eventLogOfFrameworkRun(Seq(classOf[samples.StackSpec]))

      val run = theRunAfter(_.addRunOf(eventLog))

      Then("the run should not be aborted")
      run.outcome should not be Some(NodeOutcome.Aborted)
    }

    Scenario("A run that reported that it stopped while a started test has no closing event stays stopped") {
      Given("the run of `core.test` reported that it stopped")
      val stopped = "run ended stopped"
      And("test `pops` started in that run")
      And("test `pops` has no closing event")

      val run = runAfterTheEventStreamOf(stackSpecWithPops, startedPops, stopped)

      Then("the run should be stopped")
      run.outcome shouldBe Some(NodeOutcome.Stopped)
    }
  }
}
