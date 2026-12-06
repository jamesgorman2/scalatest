package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class RunsAbortedWithReasonProcessFailedSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with ConsolidatedRuns {

  private val stackSpecWithPops: String = eventLogOfStartedSuite("StackSpec", popsTest)

  private val startedPops: String = """test "pops": TestStarting"""

  private def givenTheBackground(): Unit = {
    Given("test `pops` of suite `StackSpec` was opened in the run of `core.test`")
    And("test `pops` has no closing event")
  }

  private def shouldBeAbortedWithReasonProcessFailed(run: ConsolidatedRun): Unit = {
    Then("the run should be aborted with reason process failed")
    (run.outcome, run.reason) shouldBe ((Some(NodeOutcome.Aborted), Some(RunAbortReason.ProcessFailed)))
  }

  Feature("Runs aborted with reason process failed") {
    info("The consolidation aborts a run with reason process failed in each case that a Rule of this Feature states.")
    info("A suite, scope or test ran where an event that ScalaTest sends reports it or a node below it. A node's closing event is the event that reports how that node ended.")
    info(
      "A suite, scope or test is opened where an event that ScalaTest sends reports that the node started. A suite whose `run` is called directly, such as a suite that a test runs or a suite nested in a `DocSpec`, is never opened."
    )

    Rule("A run that does not finish is aborted with reason process failed") {
      Scenario("A run that does not finish is aborted with reason process failed") {
        When("the run of `core.test` does not finish")
        val run = rootAfterRunOf("run started").onlyRunOfCoreTest

        shouldBeAbortedWithReasonProcessFailed(run)
      }
    }

    Rule("A run that reported that it completed is aborted with reason process failed where its test worker then ends without writing its result") {
      Scenario("A run that reported that it completed is aborted with reason process failed where its test worker ends without writing its result") {
        Given("the run of `core.test` reported that it completed")
        And("every suite, scope and test that ran in the run has a closing event")
        val consolidation = started()
        val stackSpecWithPopsSucceeded = eventLogOfSuite("StackSpec", popsTest, startedPops, """test "pops": TestSucceeded""")
        val run = consolidation.addRunIn(workerAt(0, 0), TestRunPart.Events(completedRunOf(stackSpecWithPopsSucceeded)))

        When("the run's test worker ends without writing its result")
        run.workerEnded(wroteResult = false)

        shouldBeAbortedWithReasonProcessFailed(consolidation.rootAfterEndingInto().onlyRunOfCoreTest)
      }
    }

    Rule("A run that reported that it completed is aborted with reason process failed where a suite, scope or test that ran in it has no closing event") {
      info("A suite, scope or test that has no closing event does not abort the run where it is:")
      info("- a suite that was never opened; or")
      info("- below a suite whose closing event reports that the suite aborted.")
      info("A run that reported that it aborted or stopped keeps that outcome, whether or not a suite, scope or test that ran in it has no closing event.")

      Scenario("A run that reported that it completed while an opened test has no closing event is aborted with reason process failed") {
        givenTheBackground()
        Given("the run reported that it completed")
        val completed = completedRunEnding
        And("suite `StackSpec` completed")
        val stackSpecCompleted = """suite "StackSpec": SuiteCompleted"""

        When("the run's event stream ends")
        val run = rootAfterRunOf(runEndingWith(completed, stackSpecWithPops, startedPops, stackSpecCompleted)).onlyRunOfCoreTest

        shouldBeAbortedWithReasonProcessFailed(run)
      }

      Scenario("A run that reported that it completed is not aborted where an opened test that has no closing event is below a suite that aborted") {
        givenTheBackground()
        Given("the run reported that it completed")
        val completed = completedRunEnding
        And("suite `StackSpec` aborted")
        val stackSpecAborted = """suite "StackSpec": SuiteAborted"""

        When("the run's event stream ends")
        val run = rootAfterRunOf(runEndingWith(completed, stackSpecWithPops, startedPops, stackSpecAborted)).onlyRunOfCoreTest

        Then("the run should not be aborted")
        run.outcome should not be Some(NodeOutcome.Aborted)
      }

      Scenario("A run that reported that it stopped while an opened test has no closing event stays stopped") {
        givenTheBackground()
        Given("the run reported that it stopped")
        val stopped = Vector("run ended stopped")

        When("the run's event stream ends")
        val run = rootAfterRunOf(runEndingWith(stopped, stackSpecWithPops, startedPops)).onlyRunOfCoreTest

        Then("the run should be stopped")
        run.outcome shouldBe Some(NodeOutcome.Stopped)
      }
    }
  }
}
