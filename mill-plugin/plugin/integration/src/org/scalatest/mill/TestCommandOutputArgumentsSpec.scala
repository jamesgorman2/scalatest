package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.HumanReadableOutputPlace.InTestsTxt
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

  private final case class OutputArgumentNotTaken(arguments: Seq[String], argument: String)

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

    Scenario("With a bare -o, stdout holds no consolidated output", AreaTag.Capture) {
      calculatorSuiteRunWithBareO { (build, result) =>
        stdoutShouldHoldNoConsolidatedOutput(Then, result)
        // In this spec, a test command that failed before any test started would pass each check that output is absent.
        shouldHaveRun(build, result, addsTwoNumbersMarker)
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

    val outputArgumentsNotTaken = Seq(
      OutputArgumentNotTaken(Seq("-oJ"), "-oJ"),
      OutputArgumentNotTaken(Seq("-oD"), "-oD"),
      OutputArgumentNotTaken(Seq("-oHz"), "-oHz"),
      OutputArgumentNotTaken(Seq("-fJH", "tests.txt"), "-fJH"),
      OutputArgumentNotTaken(Seq("-fHC", "tests.txt"), "-fHC"),
      OutputArgumentNotTaken(Seq("-fw", "tests.txt"), "-fw")
    )

    for (notTaken <- outputArgumentsNotTaken) {
      Scenario(s"The output argument ${notTaken.argument} fails the test command before any test starts") {
        sharedStackSuiteBuild.use { build =>
          givenTheBackground()
          val result = whenInvokedWith(notTaken.arguments*)(build.runTestCommand)

          theTestCommandShouldFail(Then, result, s"naming ${notTaken.argument}", s"was given: ${notTaken.argument}")
          neitherTestShouldHaveRun(And, build)
          stdoutShouldHoldNoConsolidatedOutput(And, result)
        }
      }
    }

    Scenario("-oHP writes the human-readable output to stdout") {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-oHP")(build.runTestCommand)

        placeShouldHoldTheHumanReadableOutput(Then, OnStdout, build, result)
      }
    }

    val fileArgumentsHoldingHAndP = Seq("-fHP", "-fPH")

    for (argument <- fileArgumentsHoldingHAndP) {
      Scenario(s"-o $argument tests.txt writes the human-readable output to the file tests.txt", InTestsTxt.areaTags*) {
        sharedStackSuiteBuild.use { build =>
          givenTheBackground()
          val result = whenInvokedWith("-o", argument, "tests.txt")(build.runTestCommand)

          placeShouldHoldTheHumanReadableOutput(Then, InTestsTxt, build, result)
        }
      }
    }

    val outputArgumentsHoldingOnlyP = Seq(Seq("-oP"), Seq("-fP", "tests.txt"))

    for (arguments <- outputArgumentsHoldingOnlyP) {
      Scenario(s"The tests run under ${arguments.mkString(" ")}") {
        sharedStackSuiteBuild.use { build =>
          givenTheBackground()
          val result = whenInvokedWith(arguments*)(build.runTestCommand)

          theTestShouldHaveRun(Then, StackSuiteSample.pushesMarker, build, result)
        }
      }
    }

    val ordersAndRepeatsOfFHwc = Seq("-fHcw", "-fcwH", "-fHHwwcc")

    for (variant <- ordersAndRepeatsOfFHwc) {
      Scenario(s"$variant writes the output that -fHwc writes", InTestsTxt.areaTags*) {
        sharedStackSuiteBuild.use { build =>
          givenTheBackground()
          val result = whenInvokedWith("-fHwc", "tests.txt", variant, "other.txt")(build.runTestCommand)

          theFileShouldHoldTheSameHumanReadableOutputAs(Then, build, os.sub / "other.txt", HumanReadableOutputFile.testsTxt, result)
        }
      }
    }

    val charactersOnAnOWithNoOutputLetter = Seq("w", "c")

    for (character <- charactersOnAnOWithNoOutputLetter) {
      Scenario(s"-o$character writes no consolidated output to stdout") {
        sharedStackSuiteBuild.use { build =>
          givenTheBackground()
          val result = whenInvokedWith(s"-o$character")(build.runTestCommand)

          stdoutShouldHoldNoConsolidatedOutput(Then, result)
          shouldHaveRun(build, result, StackSuiteSample.pushesMarker)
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

    val twoOutputFilesNamingOneFile = Seq(
      Seq("-fH", "tests.txt", "-fH", "tests.txt"),
      Seq("-fH", "tests.txt", "-fJ", "tests.txt"),
      Seq("-fH", "tests.txt", "-fJ", "reports/../tests.txt")
    )

    for (arguments <- twoOutputFilesNamingOneFile) {
      Scenario(s"Two -f arguments that name one file fail the test command, naming the file: ${arguments.mkString(" ")}") {
        sharedStackSuiteBuild.use { build =>
          givenTheBackground()
          val result = whenInvokedWith(arguments*)(build.runTestCommand)

          theTestCommandShouldFail(Then, result, "naming tests.txt", "both name ", s"${java.io.File.separator}tests.txt")
          neitherTestShouldHaveRun(And, build)
          stdoutShouldHoldNoConsolidatedOutput(And, result)
        }
      }
    }
  }
}
