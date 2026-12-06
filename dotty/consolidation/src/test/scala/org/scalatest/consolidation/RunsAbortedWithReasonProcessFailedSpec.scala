package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class RunsAbortedWithReasonProcessFailedSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private val stackSpecWithPops: String =
    """
    run started
    structure
      suite "StackSpec", class "samples.StackSpec"
        test "pops", label "- pops"
    suite "StackSpec": SuiteStarting
    """

  private val startedPops: String = """test "pops": TestStarting"""

  private def runAfterTheEventStreamOf(eventLogParts: String*): ConsolidatedRun = {
    val consolidation = started()
    When("the run's event stream ends")
    consolidation.addRunOf(eventLogParts.map(TestRunPart.Events(_))*)
    consolidation.rootAfterEndingInto().onlyRunOfCoreTest
  }

  private def shouldBeAbortedWithReasonProcessFailed(run: ConsolidatedRun): Unit = {
    Then("the run should be aborted with reason process failed")
    (run.outcome, run.reason) shouldBe ((Some(NodeOutcome.Aborted), Some(RunAbortReason.ProcessFailed)))
  }

  Feature("Runs aborted with reason process failed") {
    info("A suite, scope or test ran where an event that ScalaTest sends reports it or a node below it. A node's closing event is the event that reports how that node ended.")
    info(
      "A suite, scope or test is opened where an event that ScalaTest sends reports that the node started. A suite whose `run` is called directly, such as a suite that a test runs or a suite nested in a `DocSpec`, is never opened."
    )

    info("Rule: A run that does not finish is aborted with reason process failed")

    Scenario("A run that does not finish is aborted with reason process failed") {
      Given("the event stream of the run of `core.test` does not record how the run ended")

      val run = runAfterTheEventStreamOf("run started")

      shouldBeAbortedWithReasonProcessFailed(run)
    }

    info(
      "Rule: A run that reported that it completed is aborted with reason process failed where a suite, scope or test that ran in it, other than a pseudo-suite or a suite that was never opened, has no closing event and is not below a suite whose closing event reports that the suite aborted"
    )
    info("A run that reported that it aborted or stopped keeps that outcome, whether or not a suite, scope or test that ran in it has no closing event.")

    Scenario("A run that reported that it completed while a started test has no closing event is aborted with reason process failed") {
      Given("the run of `core.test` reported that it completed")
      val completed = "run ended completed"
      And("suite `StackSpec` completed in that run while its test `pops` was running")
      val stackSpecCompleted = """suite "StackSpec": SuiteCompleted"""
      And("test `pops` has no closing event")

      val run = runAfterTheEventStreamOf(stackSpecWithPops, startedPops, stackSpecCompleted, completed)

      shouldBeAbortedWithReasonProcessFailed(run)
    }

    Scenario("A run that reported that it completed while a started test has no closing event is not aborted where the test's suite aborted") {
      Given("the run of `core.test` reported that it completed")
      val completed = "run ended completed"
      And("suite `StackSpec` aborted in that run while its test `pops` was running")
      val stackSpecAborted = """suite "StackSpec": SuiteAborted"""
      And("test `pops` has no closing event")

      val run = runAfterTheEventStreamOf(stackSpecWithPops, startedPops, stackSpecAborted, completed)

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
