package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class RunsAbortedWithReasonProcessFailedSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private val stackSpecWithPops: String = eventLogOfStartedSuite("StackSpec", """test "pops", label "- pops"""")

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

    info("Rule: A run that reported that it completed is aborted with reason process failed where a suite, scope or test that ran in it has no closing event")
    info("A suite, scope or test that has no closing event does not abort the run where it is:")
    info("- a pseudo-suite;")
    info("- a suite that was never opened; or")
    info("- below a suite whose closing event reports that the suite aborted.")
    info("A run that reported that it aborted or stopped keeps that outcome, whether or not a suite, scope or test that ran in it has no closing event.")

    Scenario("A run that reported that it completed while an opened test has no closing event is aborted with reason process failed") {
      Given("the run of `core.test` reported that it completed")
      val completed = completedRunEnding
      And("suite `StackSpec` completed in that run after its test `pops` was opened")
      val stackSpecCompleted = """suite "StackSpec": SuiteCompleted"""
      And("test `pops` has no closing event")

      val run = runAfterTheEventStreamOf(runEndingWith(completed, stackSpecWithPops, startedPops, stackSpecCompleted))

      shouldBeAbortedWithReasonProcessFailed(run)
    }

    Scenario("A run that reported that it completed is not aborted where an opened test that has no closing event is below a suite that aborted") {
      Given("the run of `core.test` reported that it completed")
      val completed = completedRunEnding
      And("suite `StackSpec` aborted in that run after its test `pops` was opened")
      val stackSpecAborted = """suite "StackSpec": SuiteAborted"""
      And("test `pops` has no closing event")

      val run = runAfterTheEventStreamOf(runEndingWith(completed, stackSpecWithPops, startedPops, stackSpecAborted))

      Then("the run should not be aborted")
      run.outcome should not be Some(NodeOutcome.Aborted)
    }

    Scenario("A run that reported that it stopped while an opened test has no closing event stays stopped") {
      Given("the run of `core.test` reported that it stopped")
      val stopped = Vector("run ended stopped")
      And("test `pops` was opened in that run")
      And("test `pops` has no closing event")

      val run = runAfterTheEventStreamOf(runEndingWith(stopped, stackSpecWithPops, startedPops))

      Then("the run should be stopped")
      run.outcome shouldBe Some(NodeOutcome.Stopped)
    }
  }
}
