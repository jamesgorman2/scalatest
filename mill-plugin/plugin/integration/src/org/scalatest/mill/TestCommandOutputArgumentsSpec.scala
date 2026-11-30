package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.HumanReadableOutputPlace.OnStdout
import org.scalatest.mill.tags.AreaTag
import org.scalatest.mill.tags.Arguments

import scala.util.matching.Regex

@Arguments
final class TestCommandOutputArgumentsSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with StackSuiteFixture {

  private val sharedCalculatorSuiteBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.arguments, WorkspaceReset.noModuleFolders.and(WorkspaceReset.noMarkersFolder))(_.addSuites("CalculatorSuite"))

  private val addsTwoNumbersMarker: TestMarker = TestMarker("CalculatorSuite", "adds two numbers", "addsTwoNumbers")

  private val calculatorSuiteOutput: Seq[String] = Seq(
    "[core.test]",
    "  Run 1:",
    "    CalculatorSuite:",
    "      - adds two numbers",
    "    [stdout] dividing now"
  )

  private val calculatorSuiteSummaryLine: String =
    "Suites: 1 of 1 completed, 0 aborted. Tests: 1 of 1 run: succeeded 1, failed 0, canceled 0, ignored 0, pending 0"

  private val testCommandTaskName: String = "org.scalatest.mill.TestCommandModule/test"

  private def isMillsTaskNameLine(prefix: String, line: String): Boolean =
    // On stderr, after the task's prefix, Mill writes the task's name when it starts and the name with its duration
    // when it ends.
    line.matches(Regex.quote(prefix + testCommandTaskName) + """( [0-9]+(\.[0-9]+)?(ms|s|m))?""")

  private def givenCalculatorSuite(): Unit = Given("core.test holds CalculatorSuite, whose test adds two numbers writes dividing now to stdout")

  private def calculatorSuiteRunWithTickerAndColour(): TestCommandResult = {
    givenCalculatorSuite()
    And("Mill colours its console output")
    And("Mill's ticker is on")
    When("mill scalatest/test core.test is invoked")
    sharedCalculatorSuiteBuild.use(_.runTestCommandWithTickerAndColour("core.test"))
  }

  private def calculatorSuiteRunWithBareO[A](checks: (FixtureBuild, TestCommandResult) => A): A = {
    givenCalculatorSuite()
    sharedCalculatorSuiteBuild.use { build =>
      checks(build, whenInvokedWith("-o")(build.runTestCommand))
    }
  }

  private def testCommandPrefixOf(result: TestCommandResult): String =
    result.prefixedHumanReadableLines.headOption
      .flatMap(TestCommandResult.millPrefix.findPrefixOf)
      .getOrElse(fail("no line of the human-readable output carries Mill's prefix"))

  Feature("Output arguments") {

    Scenario("With no -o, stdout holds the human-readable output", AreaTag.Capture) {
      val result = calculatorSuiteRunWithTickerAndColour()

      Then("the human-readable output should be Run 1:, holding the suite and then the test's line, then the summary line")
      withClue(result.debugString) {
        result.treeLines shouldBe calculatorSuiteOutput
        result.summaryLine shouldBe Some(calculatorSuiteSummaryLine)
      }
    }

    Scenario("With no -o, no other line on stdout carries the test command's prefix", AreaTag.Capture) {
      val result = calculatorSuiteRunWithTickerAndColour()

      Then("no line on stdout but those of the human-readable output should carry the test command's prefix")
      withClue(result.debugString) {
        val prefix = testCommandPrefixOf(result)
        result.stdoutLines.filter(_.startsWith(prefix)) shouldBe result.prefixedHumanReadableLines
      }
    }

    Scenario("With no -o, no line on stderr other than Mill's line naming the task carries the test command's prefix", AreaTag.Capture) {
      val result = calculatorSuiteRunWithTickerAndColour()

      Then("no line on stderr other than Mill's own line naming the task should carry the test command's prefix")
      withClue(result.debugString) {
        val prefix = testCommandPrefixOf(result)
        result.stderrLines.filter(_.startsWith(prefix)).filterNot(isMillsTaskNameLine(prefix, _)) shouldBe empty
      }
    }

    Scenario("With a bare -o, the console holds none of the run's lines", AreaTag.Capture) {
      calculatorSuiteRunWithBareO { (build, result) =>
        Then("no line on the console should hold dividing now")
        shouldHaveRun(build, result, addsTwoNumbersMarker)
        withClue(result.debugString) {
          result.consoleLines.filter(_.contains("dividing now")) shouldBe empty
        }
      }
    }

    Scenario("With no -o, the human-readable output on stdout is in colour") {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        And("Mill colours its console output")
        val result = whenInvokedWith()(build.runTestCommandWithColour)

        theFailedPopsLineShouldBeRed(Then, OnStdout, build, result)
      }
    }

    Scenario("-oHw writes the human-readable output to stdout without colour") {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        And("Mill colours its console output")
        val result = whenInvokedWith("-oHw")(build.runTestCommandWithColour)

        placeShouldHoldTheHumanReadableOutput(Then, OnStdout, build, result)
        noLineShouldCarryAColour(And, OnStdout, build, result)
      }
    }
  }
}
