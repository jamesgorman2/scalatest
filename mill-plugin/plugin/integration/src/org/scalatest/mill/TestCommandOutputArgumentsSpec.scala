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
    with SingleModuleFixture {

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

  private val sharedStackSuiteBuild: SharedFixtureBuild =
    sharedFixtureBuild(
      FixtureName.arguments,
      WorkspaceReset.noModuleFolders
        .and(WorkspaceReset.noMarkersFolder)
        .and(WorkspaceReset.nothingAt(os.sub / "tests.txt", os.sub / "other.txt", os.sub / "report.json", os.sub / "reports"))
    )(_.addSuites("StackSuite"))

  private val pushesMarker: String = "StackSuite.pushes"

  private val colourMarker: Regex = """\{(red|green|yellow|cyan|reset|sgr [^}]*)\}""".r

  private def givenCalculatorSuite(): Unit = Given("core.test holds CalculatorSuite, whose test adds two numbers writes dividing now to stdout")

  private def givenStackSuite(): Unit = Given("core.test holds StackSuite, an AnyFunSuite whose test pushes succeeds and whose test pops fails")

  private def whenInvokedWith(arguments: String*)(run: Seq[String] => TestCommandResult): TestCommandResult = {
    val testCommandArguments = "core.test" +: arguments
    When(s"mill scalatest/test ${testCommandArguments.mkString(" ")} is invoked")
    run(testCommandArguments)
  }

  private def thenTheTestCommandShouldFail(result: TestCommandResult, messageDescription: String, messageTexts: String*): Unit = {
    Then(s"Mill should report that the test command failed, with a message $messageDescription")
    shouldFail(result)
    messageTexts.foreach(shouldWriteToTheConsole(result, _))
  }

  private def andNeitherTestShouldHaveRun(build: FixtureBuild): Unit = {
    And("neither pushes nor pops should have run")
    build.anyTestWorkerStarted shouldBe false
  }

  private def andStdoutShouldHoldNoConsolidatedOutput(result: TestCommandResult): Unit = {
    And("stdout should hold no consolidated output")
    shouldHoldNoConsolidatedOutput(result)
  }

  private def thenStdoutShouldHoldNoConsolidatedOutput(result: TestCommandResult): Unit = {
    Then("stdout should hold no consolidated output")
    shouldHoldNoConsolidatedOutput(result)
  }

  private def shouldHoldNoConsolidatedOutput(result: TestCommandResult): Unit =
    withClue(result.debugString) {
      result.treeLines shouldBe empty
      result.summaryLinesAnywhereOnTheConsole shouldBe empty
    }

  private def thenStdoutShouldHoldTheHumanReadableOutput(result: TestCommandResult): Unit = {
    Then("stdout should hold the human-readable output")
    withClue(result.debugString) {
      result.treeLines.map(_.trim) should contain allOf ("StackSuite:", "- pushes", "- pops *** FAILED ***")
      result.summaryLine shouldBe defined
    }
  }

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
          andStdoutShouldHoldNoConsolidatedOutput(result)
        }
      }
    }

    Scenario("-oHP writes the human-readable output to stdout") {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val result = whenInvokedWith("-oHP")(build.runTestCommand)

        thenStdoutShouldHoldTheHumanReadableOutput(result)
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

    val charactersOnAnOWithNoOutputLetter = Seq("w", "c")

    for (character <- charactersOnAnOWithNoOutputLetter) {
      Scenario(s"-o$character writes no consolidated output to stdout") {
        sharedStackSuiteBuild.use { build =>
          givenStackSuite()
          val result = whenInvokedWith(s"-o$character")(build.runTestCommand)

          thenStdoutShouldHoldNoConsolidatedOutput(result)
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

    Scenario("The formatting character w on -oH reaches stdout's human-readable output, which has no colour") {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        And("Mill colours its console output")
        val result = whenInvokedWith("-oHw")(build.runTestCommandWithColour)

        thenStdoutShouldHoldTheHumanReadableOutput(result)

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
      Scenario(s"Two -f arguments that name one file, ${arguments.mkString(" ")}, fail the test command, naming the file") {
        sharedStackSuiteBuild.use { build =>
          givenStackSuite()
          val result = whenInvokedWith(arguments*)(build.runTestCommand)

          thenTheTestCommandShouldFail(result, "naming tests.txt", "both name ", s"${java.io.File.separator}tests.txt")
          andNeitherTestShouldHaveRun(build)
          andStdoutShouldHoldNoConsolidatedOutput(result)
        }
      }
    }
  }

  Feature("Output files") {

    Scenario("An -fH as the last argument fails the test command before any test starts") {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val result = whenInvokedWith("-fH")(build.runTestCommand)

        thenTheTestCommandShouldFail(result, "saying that -fH takes a path", "-fH takes a path")
        andNeitherTestShouldHaveRun(build)
        andStdoutShouldHoldNoConsolidatedOutput(result)
      }
    }

    val charactersOnAnFj = Seq("c", "w", "d")

    for (character <- charactersOnAnFj) {
      Scenario(s"An -fJ with the character $character writes the JSON output") {
        sharedStackSuiteBuild.use { build =>
          givenStackSuite()
          val result = whenInvokedWith(s"-fJ$character", "report.json")(build.runTestCommand)

          Then("the file report.json should hold JSON output whose root holds the module node core.test")
          withClue(result.debugString) {
            val json = build.jsonOutput
            json.kind shouldBe NodeKind.Root
            json.contentNames shouldBe Seq("core.test")
          }
        }
      }
    }
  }
}
