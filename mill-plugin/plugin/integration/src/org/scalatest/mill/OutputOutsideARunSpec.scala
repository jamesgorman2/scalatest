package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag

final class OutputOutsideARunSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with CapturedOutputBuilds {

  Feature("Output captured outside a run") {
    info("Mill runs the selected test modules' tests in an evaluation nested inside `scalatest/test`. Before that evaluation, `scalatest/test` checks each selected JVM test module in another nested evaluation, the check.")
    info("`scalatest/test`'s own output is what is written on `scalatest/test`'s own thread, or in work that the thread hands to Mill's task pool, outside a task of either evaluation.")
    info("The output that a task of either evaluation writes outside any run, and `scalatest/test`'s own output, are captured against the most specific node they can be tied to.")

    Rule("A task's output is captured against the one selected test module whose tests depend on the task") {
      Scenario("A compile warning of a selected test module is captured against that test module", AreaTag.Capture) {
        val (result, json) = withCapturedOutputFixture { fixture =>
          Given("compiling `core.test` warns that a match may not be exhaustive")
          fixture.addCompileWarningThatAMatchMayNotBeExhaustive()
          When("Priya runs `scalatest/test` on `core.test`")
          fixture.runScalatestTestWritingJsonOutputOn("core.test")
        }

        Then("`core.test` should have the warning that a match may not be exhaustive captured against it")
        withClue(s"${result.debugString}\nin ${ujson.write(json.raw, indent = 2)}\n") {
          json.node(NodeKind.Module, "core.test").stderrLines.filter(_.contains("match may not be exhaustive")) should not be empty
        }
      }
    }

    Rule("`scalatest/test`'s own output is captured against the root") {
      info("`scalatest/test`'s own output also includes what Mill writes to standard output or standard error rather than through its logger.")

      Scenario("Output that Mill writes to stderr for `scalatest/test` while the consolidation is open is captured against the root", AreaTag.Capture) {
        val json = withCapturedOutputFixture { fixture =>
          Given("`core.test` has an input, `flakyInput`, whose value Mill warns about the first time it serializes the value")
          fixture.addInputThatMillWarnsAboutTheFirstTimeItSerializesTheValue()
          And("the consolidation of Priya's evaluation of `scalatest/test` on `core.test` is open")
          fixture.openTheConsolidationOn("core.test")
          When("Mill first serializes `flakyInput`")
          fixture.serializeTheInputFirst()
        }

        Then("the root should have the line naming `core.test.flakyInput` captured against it")
        withClue(s"in ${ujson.write(json.raw, indent = 2)}\n") {
          json.stderrLines.filter(_.contains("core.test.flakyInput")) should have size 1
        }
      }
    }

    Rule("Output of another task named on the same `mill` command line is not captured") {
      info("That output reaches Mill's console, even while the consolidation is open.")

      Scenario("Output of another task named on the same `mill` command line reaches Mill's console, with Mill's ticker on", AreaTag.Capture) {
        val result = withCapturedOutputFixture { fixture =>
          Given("the build's task `banner` writes the line `building banner`")
          fixture.addTaskWritingTheLine("banner", "building banner")
          And("Mill's ticker is on")
          fixture.turnOnMillsTicker()
          When("Priya runs `banner` on the same `mill` command line as `scalatest/test` on `core.test`")
          fixture.runOnTheSameCommandLineAsScalatestTestOn("banner", "core.test")
        }

        val bannerLines = result.consoleLinesOutsideHumanReadableOutput.filter(_.endsWith("building banner"))

        Then("Mill's console should show the line `building banner` outside the consolidated output")
        withClue(result.debugString) {
          bannerLines should have size 1
        }

        And("Mill's console should show Mill's prefix before the line `building banner`")
        withClue(result.debugString) {
          MillCommandResult.millPrefix.findPrefixOf(bannerLines.head) shouldBe defined
        }
      }
    }
  }
}
