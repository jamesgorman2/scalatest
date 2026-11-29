package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableOutputsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs {

  private val failedRun = runOfCalculatorSuite("""test "adds": TestStarting""", """test "adds": TestFailed(duration: 12)""")

  Feature("Several human-readable outputs") {

    Scenario("Each output's formatting characters apply to that output alone") {
      Given("an output with `w` and an output with `d`")
      val uncoloured = new OutputSink
      val withDurations = new OutputSink
      val consolidation = Consolidation.start(
        Vector(uncoloured.uncoloured, withDurations.withFormatting(FormattingCharacter.Durations))
      )

      When("the library consolidates into both outputs a run whose test adds fails")
      consolidation.addRunOf(failedRun)
      consolidation.end()

      Then("the output with `w` has no colour and no duration")
      uncoloured.linesWithoutSummaryLine.last shouldBe "    - adds *** FAILED ***"
      And("the output with `d` is in colour, with the duration")
      withDurations.colourMarkedOutput.treeLines.last shouldBe "    {red}- adds *** FAILED *** (12 milliseconds){reset}"
    }

    Scenario("Every output is written from the one consolidated tree") {
      Given("two outputs with the same formatting characters")
      val first = new OutputSink
      val second = new OutputSink
      val consolidation = Consolidation.start(Vector(first.coloured, second.coloured))

      When("the library consolidates a run into both")
      consolidation.addRunOf(failedRun)
      consolidation.end()

      Then("both receive the same lines, including the summary line")
      first.lines should not be empty
      second.lines shouldBe first.lines
    }

    Scenario("Each output is written once, in the order its sink was given, then each JSON output in the order its sink was given") {
      Given("two human-readable outputs and two JSON outputs, each recording when it is written")
      var written = Vector.empty[String]
      val consolidation = Consolidation.start(
        Vector(
          HumanReadableOutputSink(_ => written :+= "first"),
          HumanReadableOutputSink(_ => written :+= "second")
        ),
        jsonSinks = Vector(JsonOutputSink(_ => written :+= "first json"), JsonOutputSink(_ => written :+= "second json"))
      )
      consolidation.addRunOf(failedRun)

      When("the consolidation ends")
      consolidation.end()

      Then("the human-readable outputs are written in the order given, then the JSON outputs in the order given")
      written shouldBe Vector("first", "second", "first json", "second json")
    }

    Scenario("Each JSON output, whatever its filtering characters, receives the same JSON output") {
      Given("a JSON output with no filtering character and a JSON output with `c`")
      val unfiltered = new JsonSink
      val withC = new JsonSink
      val consolidation =
        Consolidation.start(jsonSinks = Vector(JsonOutputSink(unfiltered), JsonOutputSink(withC, Set(FilteringCharacter.SucceededTests))))

      When("the library consolidates a run into both")
      consolidation.addRunOf(failedRun)
      consolidation.end()

      Then("both receive the same JSON output, once each")
      unfiltered.texts should have size 1
      withC.texts shouldBe unfiltered.texts
    }

    Scenario("A consolidation started with no human-readable output still writes its JSON output") {
      Given("a consolidation started with a JSON sink and no human-readable output")
      val json = new JsonSink
      val consolidation = Consolidation.start(jsonSinks = Vector(JsonOutputSink(json)))

      When("the library consolidates a run")
      consolidation.addRunOf(failedRun)
      consolidation.end()

      Then("the JSON output is written once")
      json.texts should have size 1
    }
  }
}
