package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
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

  private def failedRunConsolidatedIntoOutputsWithWAndD(): (OutputSink, OutputSink) = {
    Given("a run of CalculatorSuite, whose test adds failed after 12 milliseconds")
    And("an output with `w`")
    val uncoloured = new OutputSink
    And("an output with `d`")
    val withDurations = new OutputSink
    val consolidation = Consolidation.start(Vector(uncoloured.uncoloured, withDurations.withFormatting(FormattingCharacter.Durations)))

    When("the library consolidates it into both outputs")
    consolidation.addRunOf(failedRun)
    consolidation.end()
    (uncoloured, withDurations)
  }

  Feature("Several human-readable outputs") {

    Scenario("`d` on one output adds no duration to another output") {
      val (uncoloured, _) = failedRunConsolidatedIntoOutputsWithWAndD()

      Then("the output with `w` shows the line `- adds *** FAILED ***`")
      uncoloured.linesWithoutSummaryLine.last shouldBe "    - adds *** FAILED ***"
    }

    Scenario("`w` on one output leaves another output in colour") {
      val (_, withDurations) = failedRunConsolidatedIntoOutputsWithWAndD()

      Then("the output with `d` shows the line `- adds *** FAILED *** (12 milliseconds)` in red")
      withDurations.colourMarkedOutput.treeLines.last shouldBe "    {red}- adds *** FAILED *** (12 milliseconds){reset}"
    }

    Scenario("Every output is written from the one consolidated tree") {
      Given("a run of CalculatorSuite")
      And("two outputs with the same formatting characters")
      val first = new OutputSink
      val second = new OutputSink
      val consolidation = Consolidation.start(Vector(first.coloured, second.coloured))

      When("the library consolidates it into both")
      consolidation.addRunOf(failedRun)
      consolidation.end()

      Then("both receive the same lines, including the summary line")
      first.lines should not be empty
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
      written.filter(Set("first", "second")) shouldBe Vector("first", "second")
      And("the JSON output first json is written before second json")
      written.filter(Set("first json", "second json")) shouldBe Vector("first json", "second json")
    }

    Scenario("Every JSON output receives the same JSON") {
      Given("two JSON outputs")
      val first = new JsonSink
      val second = new JsonSink
      val consolidation = Consolidation.start(jsonSinks = Vector(first, second))

      When("the library consolidates a run into both")
      consolidation.addRunOf(failedRun)
      consolidation.end()

      Then("both receive the same JSON")
      first.texts should not be empty
      second.texts shouldBe first.texts
    }

    Scenario("A consolidation started with no human-readable output still writes its JSON output") {
      Given("a consolidation started with a JSON output")
      And("no human-readable output")
      val json = new JsonSink
      val consolidation = Consolidation.start(jsonSinks = Vector(json))

      When("the library consolidates a run")
      consolidation.addRunOf(failedRun)
      consolidation.end()

      Then("the JSON output is written once")
      json.texts should have size 1
    }
  }
}
