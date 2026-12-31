package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.events.TestEventLogEvent
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class EmittedRunSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with ConsolidatedRuns with EmittedRuns {

  private def isStructure(event: RunEvent): Boolean =
    event.decoded match {
      case _: TestEventLogEvent.Structure => true
      case _                              => false
    }

  Feature("A failure message reaches the human-readable output unchanged") {

    Scenario("A multi-line, non-ASCII failure message shows unchanged under its test's line") {
      Given("a suite whose test fails with the two-line message `first line` and `second line: ü ß 日本 ✓`")
      And("the suite runs through `Framework`, outside Mill, given the ScalaTest runner argument that writes the run's test event log to a file")
      val eventLog = eventLogOfFrameworkRun(Seq(classOf[samples.UnicodeSuite]))

      When("the library consolidates that test event log")
      val output = colourMarkedOutputFrom(eventLog)
      val lines = output.plainTreeLines.map(_.trim)

      Then("the two lines under the failed test's line begin with `first line` and `second line: ü ß 日本 ✓`, unchanged")
      val failedLine = lines.indexOf("- reports *** FAILED ***")
      withClue(output.plainTree) {
        failedLine should be >= 0
        // The message's last line ends with the failing code's file and line, so only its start is compared.
        lines(failedLine + 1) shouldBe "first line"
        lines(failedLine + 2) should startWith("second line: ü ß 日本 ✓")
      }
    }
  }

  Feature("A test event log that ends early") {

    Scenario("A test class that runs in a wrapper suite is shown only as the wrapper suite") {
      Given("`LedgerSuite`, which the wrapper suite `RetryingSuite` wraps, has run through `Framework`")
      val eventLog = eventLogOfFrameworkRun(Seq(classOf[samples.LedgerSuite]))

      And("the run's test event log ends with the structure of `RetryingSuite`")
      val eventLogThatEndsEarly = eventLog.take(eventLog.indexWhere(isStructure) + 1)

      When("the library consolidates that test event log")
      val suites = stateAfterCoreTestRan()(run => eventLogThatEndsEarly.foreach(run.add)).topLevelSuites

      Then("the run should show `RetryingSuite` as aborted, with the reason incomplete")
      suites.filter(_.name == "RetryingSuite").map(_.outcome) shouldBe Vector(Some(NodeResultState.Aborted(AbortCause.Incomplete)))

      But("the run should not show `LedgerSuite`")
      suites.map(_.name).filter(_.endsWith("LedgerSuite")) shouldBe empty
    }
  }
}
