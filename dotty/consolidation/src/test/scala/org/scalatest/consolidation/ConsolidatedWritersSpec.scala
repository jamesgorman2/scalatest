package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.testresults.state.NodeKind
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class ConsolidatedWritersSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs {

  private val failedRun = runOfCalculatorSuite("""test "adds": TestStarting""", """test "adds": TestFailed(duration: 12)""")

  private def outputWithoutFormattingWrittenBesideOneWith(outputFormatting: OutputFormatting): ColourMarkedOutput = {
    And(s"an output with `${outputFormatting.character}`")
    val withOutputFormatting = new HumanReadableLines
    And("an output without output formattings")
    val withoutFormatting = new HumanReadableLines

    When("the library consolidates it into both outputs")
    stateOfCalculatorSuiteWhoseAddsFailedAfter12Millis.writeTo(withOutputFormatting.withFormatting(outputFormatting), withoutFormatting.coloured)
    withoutFormatting.colourMarkedOutput
  }

  Feature("Several human-readable outputs") {

    Scenario("`d` on one output adds no duration to another output") {
      Given("a run of CalculatorSuite, whose test adds failed after 12 milliseconds")
      val withoutFormatting = outputWithoutFormattingWrittenBesideOneWith(OutputFormatting.Durations)

      Then("the output without output formattings shows the line of adds with no duration, as `- adds *** FAILED ***`")
      withoutFormatting.plainTreeLines.map(_.trim) should contain("- adds *** FAILED ***")
    }

    Scenario("`w` on one output leaves another output in colour") {
      Given("a run of CalculatorSuite, whose test adds failed")
      val withoutFormatting = outputWithoutFormattingWrittenBesideOneWith(OutputFormatting.WithoutColour)

      Then("the output without output formattings shows the line of adds in red")
      withoutFormatting.unindentedTreeLines should contain("{red}- adds *** FAILED ***{reset}")
    }

    Scenario("Every output is written from the one consolidated tree") {
      Given("a run of CalculatorSuite, whose test adds failed")
      And("two outputs without output formattings")
      val first = new HumanReadableLines
      val second = new HumanReadableLines

      When("the library consolidates it into both")
      consolidateInto(Vector(first.coloured, second.coloured))(_.addRunOf(failedRun))

      Then("each shows the line `- adds *** FAILED ***`")
      atLeast(1, first.lines) should include("- adds *** FAILED ***")
      And("both receive the same lines")
      second.lines shouldBe first.lines
    }
  }

  Feature("Several writers") {

    Scenario("Each writer is called once, in the order given") {
      Given("the writers first, second and third, given in that order")
      var written = Vector.empty[String]
      val consolidation = started()
      consolidation.addRunOf(failedRun)
      consolidation.end()

      When("the ended consolidation is written to them")
      consolidation.state.writeTo(_ => written :+= "first", _ => written :+= "second", _ => written :+= "third")

      Then("each writer is called once: first, then second, then third")
      written shouldBe Vector("first", "second", "third")
    }

    Scenario("Every JSON output receives the same JSON") {
      Given("a run of CalculatorSuite, whose test adds failed")
      And("two JSON outputs")
      val first = new RecordingJsonWriter
      val second = new RecordingJsonWriter

      When("the library consolidates it into both")
      consolidateInto(Vector(first, second))(_.addRunOf(failedRun))

      Then("each holds the test adds, with the outcome failed")
      first.node(NodeKind.Test, "adds")("outcome") shouldBe text("failed")
      And("both receive the same JSON")
      second.texts shouldBe first.texts
    }

    Scenario("A consolidation written with no human-readable writer still writes its JSON output") {
      Given("a consolidation written with a JSON writer")
      And("no human-readable writer")
      val json = new RecordingJsonWriter

      When("the library consolidates a run")
      consolidateInto(Vector(json))(_.addRunOf(failedRun))

      Then("the JSON output is written once")
      json.texts should have size 1
      // One empty text would pass the check above.
      json.nodes(NodeKind.Test, "adds") should have size 1
    }
  }
}
