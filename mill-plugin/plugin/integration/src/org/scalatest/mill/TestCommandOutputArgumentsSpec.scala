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

  Feature("The test command's output arguments") {

    Scenario("With no -o, stdout holds the human-readable output and nothing else the test command writes", AreaTag.Capture) {
      Given("CalculatorSuite, whose test adds two numbers writes dividing now to stdout")
      And("Mill colours its console output")
      When("the test command runs core.test with no -o, with Mill's ticker on")
      val (result, workerStarted) = sharedCalculatorSuiteBuild.use { build =>
        (build.runTestCommandWithTickerAndColour("core.test"), build.anyTestWorkerStarted)
      }

      Then("the human-readable output is Run 1:, holding the suite and then the test's line, then the summary line")
      withClue(result.debugString) {
        result.treeLines shouldBe calculatorSuiteOutput
        result.summaryLine shouldBe Some(calculatorSuiteSummaryLine)
      }

      And("no other line on stdout, and no line on stderr but Mill's own line naming the task, carries the test command's prefix")
      val prefix = result.prefixedHumanReadableLines.headOption.flatMap(TestCommandResult.millPrefix.findPrefixOf)
      withClue(result.debugString) {
        prefix shouldBe defined
        prefix.map(found => result.stdoutLines.filter(_.startsWith(found))) shouldBe Some(result.prefixedHumanReadableLines)
        prefix.map(found => result.stderrLines.filter(_.startsWith(found)).filterNot(isMillsTaskNameLine(found, _))) shouldBe Some(Nil)
      }

      And("the test command succeeds, having started a test worker")
      shouldSucceed(result)
      workerStarted shouldBe true
    }

    Scenario("With a bare -o, the console holds no consolidated output and none of the run's lines", AreaTag.Capture) {
      Given("CalculatorSuite, whose test adds two numbers writes dividing now to stdout")
      When("the test command runs core.test with -o")
      val result = sharedCalculatorSuiteBuild.use { build =>
        build.runTestCommand("core.test", "-o")
      }
      val console = result.consoleLines

      Then("the console holds no line of human-readable output, its summary line included, and no line holding dividing now")
      withClue(result.debugString) {
        result.treeLines shouldBe empty
        console.filter(_.contains(calculatorSuiteSummaryLine)) shouldBe empty
        console.filter(_.contains("dividing now")) shouldBe empty
      }

      And("the test command succeeds")
      shouldSucceed(result)
    }
  }

  private val sharedStackSuiteBuild: SharedFixtureBuild =
    sharedFixtureBuild(
      FixtureName.arguments,
      WorkspaceReset.noModuleFolders
        .and(WorkspaceReset.noMarkersFolder)
        .and(WorkspaceReset.nothingAt(os.sub / "tests.txt", os.sub / "other.txt", os.sub / "report.json", os.sub / "reports"))
    )(_.addSuites("StackSuite"))

  private val pushesMarker: String = "StackSuite.pushes"

  private val colourMarker: Regex = """\{(red|green|yellow|cyan|reset|sgr [^}]*)\}""".r

  private def givenStackSuite(): Unit = Given("StackSuite, an AnyFunSuite whose test pushes succeeds and whose test pops fails")

  private def whenInvokedWith(arguments: String*): Unit = When(s"mill scalatest/test core.test ${arguments.mkString(" ")} is invoked")

  private def thenTheTestCommandFailsNaming(result: TestCommandResult, named: String): Unit = {
    Then(s"Mill reports that the test command failed, with a message naming $named")
    shouldFail(result)
  }

  private def andNeitherTestRan(build: FixtureBuild): Unit = {
    And("neither pushes nor pops has run")
    build.anyTestWorkerStarted shouldBe false
  }

  private def andStdoutHoldsNoConsolidatedOutput(result: TestCommandResult): Unit = {
    And("stdout holds no consolidated output")
    shouldHoldNoConsolidatedOutput(result)
  }

  private def shouldHoldNoConsolidatedOutput(result: TestCommandResult): Unit =
    withClue(result.debugString) {
      result.treeLines shouldBe empty
      result.summaryLinesAnywhereOnTheConsole shouldBe empty
    }

  private def shouldHoldTheHumanReadableOutput(result: TestCommandResult): Unit =
    withClue(result.debugString) {
      result.treeLines.map(_.trim) should contain allOf ("StackSuite:", "- pushes", "- pops *** FAILED ***")
      result.summaryLine shouldBe defined
    }

  private def shouldHaveRunPushes(build: FixtureBuild, result: TestCommandResult): Unit =
    withClue(result.debugString) {
      os.exists(build.markersFolder / pushesMarker) shouldBe true
    }

  Feature("Output arguments") {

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
          whenInvokedWith(arguments*)
          val result = build.runTestCommand(("core.test" +: arguments)*)

          thenTheTestCommandFailsNaming(result, argument)
          shouldWriteToTheConsole(result, s"was given: $argument")
          andNeitherTestRan(build)
          andStdoutHoldsNoConsolidatedOutput(result)
        }
      }
    }

    Scenario("-oHP writes the human-readable output to stdout") {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        whenInvokedWith("-oHP")
        val result = build.runTestCommand("core.test", "-oHP")

        Then("stdout holds the human-readable output")
        shouldHoldTheHumanReadableOutput(result)
      }
    }

    for (arguments <- Seq(Seq("-oP"), Seq("-fP", "tests.txt"))) {
      Scenario(s"The tests run under ${arguments.mkString(" ")}") {
        sharedStackSuiteBuild.use { build =>
          givenStackSuite()
          whenInvokedWith(arguments*)
          val result = build.runTestCommand(("core.test" +: arguments)*)

          Then("the test pushes has run")
          shouldHaveRunPushes(build, result)
        }
      }
    }

    for (character <- Seq("w", "c")) {
      Scenario(s"-o$character writes no consolidated output to stdout") {
        sharedStackSuiteBuild.use { build =>
          givenStackSuite()
          whenInvokedWith(s"-o$character")
          val result = build.runTestCommand("core.test", s"-o$character")

          Then("stdout holds no consolidated output")
          shouldHoldNoConsolidatedOutput(result)
        }
      }
    }

    Scenario("With no -o, the human-readable output on stdout is in colour") {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        And("Mill colours its console output")
        whenInvokedWith()
        val result = build.runTestCommandWithColour("core.test")

        Then("in the human-readable output on stdout, the line - pops *** FAILED *** is red")
        withClue(result.debugString) {
          result.colourMarkedTreeLines.map(_.trim).filter(_.contains("- pops *** FAILED ***")) shouldBe Seq("{red}- pops *** FAILED ***{reset}")
        }
      }
    }

    Scenario("The formatting character w on -oH reaches stdout's human-readable output, which has no colour") {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        And("Mill colours its console output")
        whenInvokedWith("-oHw")
        val result = build.runTestCommandWithColour("core.test", "-oHw")

        Then("stdout holds the human-readable output")
        shouldHoldTheHumanReadableOutput(result)

        And("no line of it carries a colour")
        withClue(result.debugString) {
          result.colourMarkedHumanReadableLines.filter(line => colourMarker.findFirstIn(line).isDefined) shouldBe empty
        }
      }
    }

    Scenario("Several -f, each naming its own file, are accepted") {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val arguments = Seq("-fH", "tests.txt", "-fHw", "other.txt", "-fP", "reports/tests.txt", "-fJ", "report.json")
        whenInvokedWith(arguments*)
        val result = build.runTestCommand(("core.test" +: arguments)*)

        Then("the test pushes has run")
        shouldHaveRunPushes(build, result)

        And("the file report.json holds JSON output whose root holds the module node core.test")
        withClue(result.debugString) {
          build.jsonOutput.contentNames shouldBe Seq("core.test")
        }
      }
    }

    val twoOutputFilesNamingOneFile = Seq(
      Seq("-fH", "tests.txt", "-fH", "tests.txt"),
      Seq("-fH", "tests.txt", "-fJ", "tests.txt"),
      Seq("-fH", "tests.txt", "-fJ", "reports/../tests.txt")
    )

    for (arguments <- twoOutputFilesNamingOneFile) {
      Scenario(s"Two -f naming one file, ${arguments.mkString(" ")}, fail the test command, naming the file") {
        sharedStackSuiteBuild.use { build =>
          givenStackSuite()
          whenInvokedWith(arguments*)
          val result = build.runTestCommand(("core.test" +: arguments)*)

          thenTheTestCommandFailsNaming(result, "tests.txt")
          shouldWriteToTheConsole(result, "both name ")
          shouldWriteToTheConsole(result, s"${java.io.File.separator}tests.txt")
          andNeitherTestRan(build)
          andStdoutHoldsNoConsolidatedOutput(result)
        }
      }
    }

    Scenario("An -fH as the last argument fails the test command before any test starts") {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        whenInvokedWith("-fH")
        val result = build.runTestCommand("core.test", "-fH")

        Then("Mill reports that the test command failed, with a message saying that -fH takes a path")
        shouldFail(result)
        shouldWriteToTheConsole(result, "-fH takes a path")
        andNeitherTestRan(build)
        andStdoutHoldsNoConsolidatedOutput(result)
      }
    }

    for (character <- Seq("c", "w", "d")) {
      Scenario(s"An -fJ with the character $character writes the JSON output") {
        sharedStackSuiteBuild.use { build =>
          givenStackSuite()
          whenInvokedWith(s"-fJ$character", "report.json")
          val result = build.runTestCommand("core.test", s"-fJ$character", "report.json")

          Then("the file report.json holds JSON output whose root holds the module node core.test")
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
