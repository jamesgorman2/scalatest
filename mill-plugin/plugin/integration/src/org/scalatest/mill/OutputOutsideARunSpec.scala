package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag

final class OutputOutsideARunSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with FixtureBuilds {

  private def withCapturedOutputFixture[A](test: CapturedOutputFixture => A): A =
    withFixtureBuild(FixtureName.capturedOutput)(build => test(CapturedOutputFixture(build)))

  private def withCompiledCapturedOutputFixture[A](test: CapturedOutputFixture => A): A =
    withFixtureBuild(FixtureName.capturedOutput)(build => test(CapturedOutputFixture.compiled(build)))

  Feature("Output captured outside a run") {
    info("Mill runs the selected test modules' tests in an evaluation nested inside the test command. Before that evaluation, the test command checks each selected JVM test module in another nested evaluation, the check.")
    info("The test command's own output is what is written on the test command's own thread, or in work that the thread hands to Mill's task pool, outside a task of either evaluation.")
    info("The output that a task of either evaluation writes outside any run, and the test command's own output, are captured against the most specific node they can be tied to.")

    Scenario("Compiler output of a module upstream of a selected test module is captured against that test module", AreaTag.Capture) {
      val (result, json) = withCapturedOutputFixture { fixture =>
        Given("compiling `lib` warns that a match may not be exhaustive")
        fixture.addModuleWhoseCompileWarnsThatAMatchMayNotBeExhaustive("lib")
        And("`core.test` depends on the module `lib`")
        fixture.testModuleDependsOn("lib")
        When("Priya runs the test command on `core.test`")
        fixture.runTestCommandWritingJsonOutputOn("core.test")
      }

      Then("`core.test` should have the warning that a match may not be exhaustive captured against it")
      withClue(s"${result.debugString}\nin ${ujson.write(json.raw, indent = 2)}\n") {
        json.node(NodeKind.Module, "core.test").stderrLines.filter(_.contains("match may not be exhaustive")) should not be empty
      }
    }

    Scenario("Output that Mill writes to stderr for the test command while the consolidation is open is captured against the root", AreaTag.Capture) {
      val json = withCapturedOutputFixture { fixture =>
        Given("`core.test` has an input, `flakyInput`, whose value Mill warns about the first time it serializes the value")
        fixture.addInputThatMillWarnsAboutTheFirstTimeItSerializesTheValue()
        And("Mill first serializes `flakyInput` while the consolidation of Priya's test command on `core.test` is open")
        fixture.serializeTheInputFirstWhileTheConsolidationIsOpen()
        When("Priya runs the test command on `core.test`")
        fixture.runTestCommandWritingJsonOutputOn("core.test")._2
      }

      Then("the root should have the line naming `core.test.flakyInput` captured against it")
      withClue(s"in ${ujson.write(json.raw, indent = 2)}\n") {
        json.stderrLines.filter(_.contains("core.test.flakyInput")) should have size 1
      }
    }

    Scenario("A task named before the test command keeps its output on the console, outside the human-readable output", AreaTag.Capture) {
      val result = withCompiledCapturedOutputFixture { fixture =>
        Given("AddSuite, and the build's task banner, which writes building banner to stdout")
        When("one mill command runs banner and then the test command, with Mill's ticker on")
        fixture.runTaskThenTheTestCommandOn("banner", "core.test")
      }

      Then("the console holds building banner outside the human-readable output, with Mill's prefix")
      val bannerLines = result.consoleLinesOutsideHumanReadableOutput.filter(_.endsWith("building banner"))
      withClue(result.debugString) {
        bannerLines should have size 1
        TestCommandResult.millPrefix.findPrefixOf(bannerLines.head) shouldBe defined
      }

      And("the human-readable output is the module's line with AddSuite and its test under it, then the summary line")
      withClue(result.debugString) {
        result.treeLines shouldBe Seq("[core.test]", "  AddSuite:", "    - adds")
        result.summaryLine shouldBe Some(
          "Suites: 1 of 1 completed, 0 aborted. Tests: 1 of 1 run: succeeded 1, failed 0, canceled 0, ignored 0, pending 0"
        )
      }
    }
  }
}
