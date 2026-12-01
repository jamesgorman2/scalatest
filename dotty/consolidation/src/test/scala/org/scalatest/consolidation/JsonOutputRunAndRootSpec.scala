package org.scalatest.consolidation

import java.time.Instant
import org.scalatest.GivenWhenThen
import org.scalatest.events.RunOutcome
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class JsonOutputRunAndRootSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs {

  Feature("Runs and the root fed directly to the consolidation library") {

    Seq(
      ("completed", "run: RunCompleted", runEndedAs(RunOutcome.Completed)(), Vector.empty[(String, String)]),
      ("stopped", "run: RunStopped", runEndedAs(RunOutcome.Stopped)(), Vector("outcome" -> "stopped")),
      (
        "aborted",
        "run: RunAborted(message: \"boom\")",
        assembledRun(assembledEventStream(outcome = Some(RunOutcome.Aborted), abort = Some(runAbortedBy("""RunAborted(message: "boom")""")))),
        Vector("outcome" -> "aborted", "message" -> "boom")
      )
    ).foreach { (how, closingEvent, run, held) =>
      Scenario(s"A run node records how the run ended: a run that ended $how") {
        Given(s"a run fed directly to the library whose events are runStarted, RunStarting, $closingEvent and runEnded marking the run $how")

        When("the library writes the JSON output")
        val runNode = jsonOutputOf(rootOfRuns(run)).runNode

        Then(if (held.isEmpty) "the run node has no outcome" else s"the run node holds ${held.map((key, value) => s"\"$key\": \"$value\"").mkString(" and ")}")
        held.foreach((key, value) => runNode(key) shouldBe text(value))
        if (held.isEmpty) {
          runNode.keys should not contain "outcome"
        }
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

    Scenario("Output and failures attached to the root are written on the root: discovery fails") {
      Given("the library is fed no run")
      And("the root is given the stderr line `discovering\\n` as output and `Discovery failed` as a failure")
      val attachments = Attachments.none.withOutput(CapturedLine.Stderr("discovering\n")).withFailure("Discovery failed")

      When("the library writes the JSON output")
      val root = jsonOutputOf(consolidatedRoot(modules = Vector.empty, attachments = attachments)).root

      Then("the root holds, in order, its outcome, failures and output")
      root.keys.filter(Set("outcome", "failures", "output")) shouldBe Vector("outcome", "failures", "output")
      root("outcome") shouldBe text("aborted")
      root("failures") shouldBe arrayOf(objectOf("message" -> text("Discovery failed")))
      root("output") shouldBe arrayOf(objectOf("kind" -> text("stdio"), "stream" -> text("stderr"), "text" -> text("discovering\n")))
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
