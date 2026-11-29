package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableOutputsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs {

  private val failedRun = runOfCalculatorSuite("""test "adds": TestStarting""", """test "adds": TestFailed(duration: 12)""")

  private def outputsWrittenWhenTheConsolidationEnds(): Vector[String] = {
    Given("the human-readable outputs first and second, given in that order")
    And("the JSON outputs first json and second json, given in that order")
    var written = Vector.empty[String]
    val consolidation = Consolidation.start(
      Vector(
        HumanReadableOutputSink(_ => written :+= "first"),
        HumanReadableOutputSink(_ => written :+= "second")
      ),
      jsonSinks = Vector(_ => written :+= "first json", _ => written :+= "second json")
    )
    consolidation.addRunOf(failedRun)

    When("the consolidation ends")
    consolidation.end()
    written
  }

  private def outputWithoutFormattingCharactersConsolidatedBesideOneWith(character: FormattingCharacter, run: TestRunPart): OutputSink = {
    And(s"an output with `${character.character}`")
    val withCharacter = new OutputSink
    And("an output without formatting characters")
    val withoutFormatting = new OutputSink

    When("the library consolidates it into both outputs")
    consolidateInto(Vector(withCharacter.withFormatting(character), withoutFormatting.coloured))(_.addRunOf(run))
    withoutFormatting
  }

  Feature("Several human-readable outputs") {

    Scenario("`d` on one output adds no duration to another output") {
      Given("a run of CalculatorSuite, whose test adds failed after 12 milliseconds")
      val withoutFormatting = outputWithoutFormattingCharactersConsolidatedBesideOneWith(FormattingCharacter.Durations, failedRun)

      Then("the output without formatting characters shows the line of adds with no duration, as `- adds *** FAILED ***`")
      val addsLine = withoutFormatting.linesWithoutSummaryLine.last
      addsLine should include("- adds *** FAILED ***")
      addsLine should not include "milliseconds"
    }

    Scenario("`w` on one output leaves another output in colour") {
      Given("a run of CalculatorSuite, whose test adds failed")
      val withoutFormatting = outputWithoutFormattingCharactersConsolidatedBesideOneWith(FormattingCharacter.WithoutColour, failedRun)

      Then("the output without formatting characters shows the line of adds in red")
      val addsLine = withoutFormatting.colourMarkedOutput.treeLines.last
      addsLine should include("{red}- adds *** FAILED ***")
      addsLine should endWith("{reset}")
    }

    Scenario("Every output is written from the one consolidated tree") {
      Given("a run of CalculatorSuite, whose test adds failed")
      And("two outputs without formatting characters")
      val first = new OutputSink
      val second = new OutputSink

      When("the library consolidates it into both")
      consolidateInto(Vector(first.coloured, second.coloured))(_.addRunOf(failedRun))

      Then("each shows the line `- adds *** FAILED ***`")
      atLeast(1, first.lines) should include("- adds *** FAILED ***")
      And("both receive the same lines")
      second.lines shouldBe first.lines
    }

    Scenario("Each output is written once") {
      val written = outputsWrittenWhenTheConsolidationEnds()

      Then("each of the four outputs is written once")
      written.sorted shouldBe Vector("first", "first json", "second", "second json")
    }

    Scenario("The human-readable outputs are written before the JSON outputs") {
      val written = outputsWrittenWhenTheConsolidationEnds()

      Then("the human-readable outputs first and second are written before the JSON outputs first json and second json")
      written.take(2).sorted shouldBe Vector("first", "second")
      written.drop(2).sorted shouldBe Vector("first json", "second json")
    }

    Scenario("Each kind of output is written in the order given") {
      val written = outputsWrittenWhenTheConsolidationEnds()

      Then("the human-readable output first is written before second")
      written.filter(Vector("first", "second").contains) shouldBe Vector("first", "second")
      And("the JSON output first json is written before second json")
      written.filter(Vector("first json", "second json").contains) shouldBe Vector("first json", "second json")
    }

    Scenario("Every JSON output receives the same JSON") {
      Given("a run of CalculatorSuite, whose test adds failed")
      And("two JSON outputs")
      val first = new JsonSink
      val second = new JsonSink

      When("the library consolidates it into both")
      consolidateInto(jsonSinks = Vector(first, second))(_.addRunOf(failedRun))

      Then("each holds the test adds, with the outcome failed")
      first.node(NodeKind.Test, "adds")("outcome") shouldBe text("failed")
      And("both receive the same JSON")
      second.texts shouldBe first.texts
    }

    Scenario("A consolidation started with no human-readable output still writes its JSON output") {
      Given("a consolidation started with a JSON output")
      And("no human-readable output")
      val json = new JsonSink

      When("the library consolidates a run")
      consolidateInto(jsonSinks = Vector(json))(_.addRunOf(failedRun))

      Then("the JSON output is written once")
      json.texts should have size 1
      // One empty text would pass the check above.
      json.nodes(NodeKind.Test, "adds") should have size 1
    }
  }
}
