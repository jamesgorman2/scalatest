package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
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
    sharedFixtureBuild(FixtureName.arguments, WorkspaceReset.noModuleFolders)(_.addSuites("CalculatorSuite"))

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

  private val pushesMarker: String = "StackSuite.pushes"

  private val colourMarker: Regex = """\{(red|green|yellow|cyan|reset|sgr [^}]*)\}""".r

  private def givenCalculatorSuite(): Unit = Given("core.test holds CalculatorSuite, whose test adds two numbers writes dividing now to stdout")

  private def thenTheTestPushesShouldHaveRun(build: FixtureBuild, result: TestCommandResult): Unit = {
    Then("the test pushes should have run")
    withClue(result.debugString) {
      os.exists(build.markersFolder / pushesMarker) shouldBe true
    }
  }

  Feature("Output arguments") {

    Scenario("With no -o, stdout holds the human-readable output and nothing else the test command writes", AreaTag.Capture) {
      givenCalculatorSuite()
      And("Mill colours its console output")
      When("mill scalatest/test core.test is invoked with Mill's ticker on")
      val (result, workerStarted) = sharedCalculatorSuiteBuild.use { build =>
        (build.runTestCommandWithTickerAndColour("core.test"), build.anyTestWorkerStarted)
      }

      Then("the human-readable output should be Run 1:, holding the suite and then the test's line, then the summary line")
      withClue(result.debugString) {
        result.treeLines shouldBe calculatorSuiteOutput
        result.summaryLine shouldBe Some(calculatorSuiteSummaryLine)
      }

      And("no other line on stdout, and no line on stderr but Mill's own line naming the task, should carry the test command's prefix")
      val prefix = result.prefixedHumanReadableLines.headOption.flatMap(TestCommandResult.millPrefix.findPrefixOf)
      withClue(result.debugString) {
        prefix shouldBe defined
        prefix.map(found => result.stdoutLines.filter(_.startsWith(found))) shouldBe Some(result.prefixedHumanReadableLines)
        prefix.map(found => result.stderrLines.filter(_.startsWith(found)).filterNot(isMillsTaskNameLine(found, _))) shouldBe Some(Nil)
      }

      And("the test command should succeed, having started a test worker")
      shouldSucceed(result)
      workerStarted shouldBe true
    }

    Scenario("With a bare -o, the console holds no consolidated output and none of the run's lines", AreaTag.Capture) {
      givenCalculatorSuite()
      val result = sharedCalculatorSuiteBuild.use { build =>
        whenInvokedWith("-o")(build.runTestCommand)
      }

      Then("the console should hold no consolidated output")
      shouldHoldNoConsolidatedOutput(result)

      And("no line on the console should hold dividing now")
      withClue(result.debugString) {
        result.consoleLines.filter(_.contains("dividing now")) shouldBe empty
      }

      And("the test command should succeed")
      shouldSucceed(result)
    }

    val outputArgumentsNotTaken = Seq(
      Seq("-oJ") -> "-oJ",
      Seq("-oD") -> "-oD",
      Seq("-oHz") -> "-oHz",
      Seq("-fJH", "tests.txt") -> "-fJH",
      Seq("-fHC", "tests.txt") -> "-fHC",
      Seq("-fw", "tests.txt") -> "-fw"
    )

    for ((arguments, argument) <- outputArgumentsNotTaken) {
      Scenario(s"The output argument $argument fails the test command before any test starts") {
        sharedStackSuiteBuild.use { build =>
          givenStackSuite()
          val result = whenInvokedWith(arguments*)(build.runTestCommand)

          thenTheTestCommandShouldFail(result, s"naming $argument", s"was given: $argument")
          andNeitherTestShouldHaveRun(build)
          stdoutShouldHoldNoConsolidatedOutput(And, result)
        }
      }
    }

    Scenario("-oHP writes the human-readable output to stdout") {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val result = whenInvokedWith("-oHP")(build.runTestCommand)

        stdoutShouldHoldTheHumanReadableOutput(Then, result)
      }
    }

    val fileArgumentsHoldingHAndP = Seq("-fHP", "-fPH")

    for (argument <- fileArgumentsHoldingHAndP) {
      Scenario(s"-o $argument tests.txt writes the human-readable output to the file tests.txt", AreaTag.Json, AreaTag.HumanReadable) {
        sharedStackSuiteBuild.use { build =>
          givenStackSuite()
          val result = whenInvokedWith("-o", argument, "tests.txt")(build.runTestCommand)

          theFileShouldHoldTheHumanReadableOutput(Then, build, os.sub / "tests.txt", result)
        }
      }
    }

    val outputArgumentsHoldingOnlyP = Seq(Seq("-oP"), Seq("-fP", "tests.txt"))

    for (arguments <- outputArgumentsHoldingOnlyP) {
      Scenario(s"The tests run under ${arguments.mkString(" ")}") {
        sharedStackSuiteBuild.use { build =>
          givenStackSuite()
          val result = whenInvokedWith(arguments*)(build.runTestCommand)

          thenTheTestPushesShouldHaveRun(build, result)
        }
      }
    }

    val ordersAndRepeatsOfFHwc = Seq("-fHcw", "-fcwH", "-fHHwwcc")

    for (variant <- ordersAndRepeatsOfFHwc) {
      Scenario(s"$variant writes the output that -fHwc writes", AreaTag.Json, AreaTag.HumanReadable) {
        sharedStackSuiteBuild.use { build =>
          givenStackSuite()
          val result = whenInvokedWith("-fHwc", "tests.txt", variant, "other.txt")(build.runTestCommand)

          Then("the file other.txt should hold the same human-readable output as the file tests.txt")
          withClue(result.debugString) {
            os.read(build.workspace / "other.txt") shouldBe os.read(build.workspace / "tests.txt")
          }
        }
      }
    }

    val charactersOnAnOWithNoOutputLetter = Seq("w", "c")

    for (character <- charactersOnAnOWithNoOutputLetter) {
      Scenario(s"-o$character writes no consolidated output to stdout") {
        sharedStackSuiteBuild.use { build =>
          givenStackSuite()
          val result = whenInvokedWith(s"-o$character")(build.runTestCommand)

          stdoutShouldHoldNoConsolidatedOutput(Then, result)
        }
      }
    }

    Scenario("With no -o, the human-readable output on stdout is in colour") {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        And("Mill colours its console output")
        val result = whenInvokedWith()(build.runTestCommandWithColour)

        Then("in the human-readable output on stdout, the line - pops *** FAILED *** should be red")
        withClue(result.debugString) {
          result.colourMarkedTreeLines.map(_.trim).filter(_.contains("- pops *** FAILED ***")) shouldBe Seq("{red}- pops *** FAILED ***{reset}")
        }
      }
    }

    Scenario("-oHw writes the human-readable output to stdout without colour") {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        And("Mill colours its console output")
        val result = whenInvokedWith("-oHw")(build.runTestCommandWithColour)

        stdoutShouldHoldTheHumanReadableOutput(Then, result)

        And("no line of it should carry a colour")
        withClue(result.debugString) {
          result.colourMarkedHumanReadableLines.filter(line => colourMarker.findFirstIn(line).isDefined) shouldBe empty
        }
      }
    }

    Scenario("The tests run under several -f, each naming its own file") {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val result =
          whenInvokedWith("-fH", "tests.txt", "-fH", "other.txt", "-fP", "reports/tests.txt", "-fJ", "report.json")(build.runTestCommand)

        thenTheTestPushesShouldHaveRun(build, result)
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
          givenStackSuite()
          val result = whenInvokedWith(arguments*)(build.runTestCommand)

          thenTheTestCommandShouldFail(result, "naming tests.txt", "both name ", s"${java.io.File.separator}tests.txt")
          andNeitherTestShouldHaveRun(build)
          stdoutShouldHoldNoConsolidatedOutput(And, result)
        }
      }
    }
  }
}
