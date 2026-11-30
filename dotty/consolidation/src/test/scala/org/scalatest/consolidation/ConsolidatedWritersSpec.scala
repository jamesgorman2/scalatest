package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class ConsolidatedWritersSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs {

  private val failedRun = runOfCalculatorSuite("""test "adds": TestStarting""", """test "adds": TestFailed(duration: 12)""")

  private def outputWithoutFormattingCharactersConsolidatedBesideOneWith(character: FormattingCharacter, run: TestRunPart): HumanReadableLines = {
    And(s"an output with `${character.character}`")
    val withCharacter = new HumanReadableLines
    And("an output without formatting characters")
    val withoutFormatting = new HumanReadableLines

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
      consolidation.write(Vector(_ => written :+= "first", _ => written :+= "second", _ => written :+= "third"))

      Then("each writer is called once: first, then second, then third")
      written shouldBe Vector("first", "second", "third")
    }

    Scenario("A JSON writer given before a human-readable writer is written first") {
      Given("a JSON writer, then a human-readable writer, given in that order")
      var written = Vector.empty[String]
      val consolidation = started()
      consolidation.addRunOf(failedRun)
      consolidation.end()

      When("the ended consolidation is written to them")
      consolidation.write(Vector(JsonWriter(_ => written :+= "json"), HumanReadableWriter(_ => written :+= "human-readable")))

      Then("the whole JSON output is written before the first human-readable line")
      written.distinct shouldBe Vector("json", "human-readable")
      written.dropWhile(_ == "json") should contain only "human-readable"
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
