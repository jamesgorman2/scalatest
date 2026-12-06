package org.scalatest.consolidation

import java.time.Instant
import org.scalatest.GivenWhenThen
import org.scalatest.events.RunOutcome
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class JsonOutputRunAndRootSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs {

  Feature("Runs and the root fed directly to the consolidation library") {

    Scenario("A run node holds its run's outcome: a run that has no outcome") {
      Given("a run has no outcome")
      When("the library writes the JSON output")
      val runNode = runNodeCarrying(None, runEndedAs(RunOutcome.Completed)())

      Then("the run node should have no outcome")
      runNode.keys should not contain "outcome"
    }

    Scenario("A run node holds its run's outcome: a run that has the outcome stopped") {
      Given("a run has the outcome stopped")
      When("the library writes the JSON output")
      val runNode = runNodeCarrying(Some(NodeOutcome.Stopped), runEndedAs(RunOutcome.Stopped)())

      Then("the run node should hold \"outcome\": \"stopped\"")
      runNode("outcome") shouldBe text("stopped")
    }

    Scenario("A run node holds its run's outcome: a run that has the outcome aborted") {
      Given("a run has the outcome aborted")
      When("the library writes the JSON output")
      val runNode = runNodeCarrying(Some(NodeOutcome.Aborted), runEndedAs(RunOutcome.Aborted)())

      Then("the run node should hold \"outcome\": \"aborted\"")
      runNode("outcome") shouldBe text("aborted")
    }

    Scenario("A run node holds its run's reason: a run aborted with reason process failed") {
      Given("a run has the outcome aborted with reason process failed")
      When("the library writes the JSON output")
      val runNode = runNodeCarrying(Some(NodeOutcome.Aborted), runEndedAs(RunOutcome.Completed)(), reason = Some(RunAbortReason.ProcessFailed))

      Then("the run node should hold \"reason\": \"processFailed\"")
      runNode("reason") shouldBe text("processFailed")
    }

    for ((outcome, runOutcome) <- Vector(NodeOutcome.Aborted -> RunOutcome.Aborted, NodeOutcome.Stopped -> RunOutcome.Stopped)) {
      Scenario(s"A run node holds its run's reason: a run that has the outcome ${ outcome.toString.toLowerCase } with no reason") {
        Given(s"a run has the outcome ${ outcome.toString.toLowerCase } and no reason")
        When("the library writes the JSON output")
        val runNode = runNodeCarrying(Some(outcome), runEndedAs(runOutcome)())

        Then("the run node should have no reason")
        runNode.keys should not contain "reason"
      }
    }

    Scenario("A test open when its suite aborts is aborted, ended by the suite's abort, with no message of its own") {
      Given("a run fed directly to the library in which suite S aborts with message `boom` while its test t is running")
      val abortedSuite = suiteNode("S", endedByFailure("""SuiteAborted(message: "boom")"""))(
        testNode("t", BuiltExecution.aborted.openedAt(110L).copy(abortedAt = Some(Instant.ofEpochMilli(150L))))
      )

      When("the library writes the JSON output")
      val json = jsonOutputOfRunHolding(abortedSuite)

      Then("suite S holds the outcome aborted and the message boom")
      val suite = json.node(NodeKind.Suite, "S")
      suite("outcome") shouldBe text("aborted")
      suite("message") shouldBe text("boom")

      And("test t is aborted with no message, has a startedAt, ends at the SuiteAborted's time, and has a duration of endedAt less startedAt")
      val test = json.node(NodeKind.Test, "t")
      test("outcome") shouldBe text("aborted")
      test("startedAt") shouldBe integer(110L)
      test("endedAt") shouldBe integer(150L)
      test("duration") shouldBe integer(40L)
      test.keys should not contain "message"
    }

    Scenario("The root node holds the root's outcome") {
      Given("the root has the outcome aborted")

      When("the library writes the JSON output")
      val root = jsonOutputOf(consolidatedRoot(modules = Vector.empty, outcome = Some(NodeOutcome.Aborted))).root

      Then("the root node should hold the outcome aborted")
      root("outcome") shouldBe text("aborted")
    }

    Scenario("The root always has the caller's build tool and times from the caller's clock") {
      Given("a consolidation started with the build tool Mill 1.3.1, when the caller's clock reads 1000 milliseconds after the epoch")
      val clock = clockAt(1000L)

      When("the consolidation ends when the clock reads 1600 milliseconds after the epoch")
      val json = jsonOutputAfter(clock)(_ => clock.setTo(1600L))

      Then("the JSON output's root holds the build tool, startedAt 1000, endedAt 1600 and duration 600")
      val root = json.root
      (root("buildTool"), root("startedAt"), root("endedAt"), root("duration")) shouldBe
        ((objectOf("name" -> text("Mill"), "version" -> text("1.3.1")), integer(1000L), integer(1600L), integer(600L)))
    }

    Scenario("A module that the caller neither starts nor ends has no times") {
      Given("a run fed directly to the library whose events are runStarted, RunStarting, RunCompleted and runEnded marking the run completed")
      val eventLog =
        """
        run started
        run: RunStarting
        run: RunCompleted
        run ended completed
        """
      And("the caller neither started nor ended the run's module")

      When("the consolidation ends")
      val json = jsonOutputAfter(_.addRunOf(TestRunPart.Events(eventLog)))

      Then("the JSON output's module has no startedAt, endedAt or duration key")
      json.module.keys should contain noneOf ("startedAt", "endedAt", "duration")
    }
  }
}
