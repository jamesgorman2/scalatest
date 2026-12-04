package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag

final class OutputOutsideARunSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with CapturedOutputBuilds {

  Feature("Output captured outside a run") {
    info("Mill runs the selected test modules' tests in an evaluation nested inside the test command. Before that evaluation, the test command checks each selected JVM test module in another nested evaluation, the check.")
    info("The test command's own output is what is written on the test command's own thread, or in work that the thread hands to Mill's task pool, outside a task of either evaluation.")
    info("The output that a task of either evaluation writes outside any run, and the test command's own output, are captured against the most specific node they can be tied to.")

    info("Rule: A task's output is captured against the one selected test module whose tests depend on the task")

    Scenario("A compile warning of a selected test module is captured against that test module", AreaTag.Capture) {
      val (result, json) = withCapturedOutputFixture { fixture =>
        Given("compiling `core.test` warns that a match may not be exhaustive")
        fixture.addCompileWarningThatAMatchMayNotBeExhaustive()
        When("Priya runs the test command on `core.test`")
        fixture.runTestCommandWritingJsonOutputOn("core.test")
      }

      Then("`core.test` should have the warning that a match may not be exhaustive captured against it")
      withClue(s"${result.debugString}\nin ${ujson.write(json.raw, indent = 2)}\n") {
        json.node(NodeKind.Module, "core.test").stderrLines.filter(_.contains("match may not be exhaustive")) should not be empty
      }
    }

    info("Rule: The test command's own output is captured against the root")
    info("The test command's own output also includes what Mill writes to standard output or standard error rather than through its logger.")

    Scenario("Output that Mill writes to stderr for the test command while the consolidation is open is captured against the root", AreaTag.Capture) {
      val json = withCapturedOutputFixture { fixture =>
        Given("`core.test` has an input, `flakyInput`, whose value Mill warns about the first time it serializes the value")
        fixture.addInputThatMillWarnsAboutTheFirstTimeItSerializesTheValue()
        // The When's run of the test command opens the consolidation before its run evaluation serializes `flakyInput`.
        And("the consolidation of Priya's test command on `core.test` is open")
        When("Mill first serializes `flakyInput`")
        fixture.runTestCommandSerializingTheInputFirstWhileTheConsolidationIsOpenOn("core.test")
      }

      Then("the root should have the line naming `core.test.flakyInput` captured against it")
      withClue(s"in ${ujson.write(json.raw, indent = 2)}\n") {
        json.stderrLines.filter(_.contains("core.test.flakyInput")) should have size 1
      }
    }

    info("Rule: Output of another task named on the same `mill` command line is not captured")
    info("That output reaches Mill's console, even while the consolidation is open.")

    Scenario("Output of another task named on the same `mill` command line reaches Mill's console, with Mill's ticker on", AreaTag.Capture) {
      val result = withCapturedOutputFixture { fixture =>
        Given("the build's task `banner` writes the line `building banner`")
        fixture.addTaskWritingTheLine("banner", "building banner")
        And("Mill's ticker is on")
        fixture.turnOnMillsTicker()
        When("Priya runs `banner` on the same `mill` command line as the test command on `core.test`")
        fixture.runOnTheSameCommandLineAsTheTestCommandOn("banner", "core.test")
      }

      val bannerLines = result.consoleLinesOutsideHumanReadableOutput.filter(_.endsWith("building banner"))

      Then("Mill's console should show the line `building banner` outside the consolidated output")
      withClue(result.debugString) {
        bannerLines should have size 1
      }

      And("Mill's console should show Mill's prefix before the line `building banner`")
      withClue(result.debugString) {
        TestCommandResult.millPrefix.findPrefixOf(bannerLines.head) shouldBe defined
      }
    }
  }
}
