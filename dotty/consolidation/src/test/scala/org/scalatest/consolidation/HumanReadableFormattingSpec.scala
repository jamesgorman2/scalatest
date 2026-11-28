package org.scalatest.consolidation

import java.time.Instant
import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableFormattingSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  import HumanReadableFormattingSpec.*

  private def outputAfter(formattingCharacters: FormattingCharacter*)(act: Consolidation => Unit): OutputSink = {
    val output = new OutputSink
    val consolidation = Consolidation.start(Vector(output.withFormatting(formattingCharacters*)), startedAt = Some(Instant.ofEpochMilli(1000L)))
    act(consolidation)
    consolidation.end(Some(Instant.ofEpochMilli(4500L)))
    output
  }

  private def treeWithDurations(act: Consolidation => Unit): String =
    outputAfter(FormattingCharacter.WithoutColour, FormattingCharacter.Durations)(act).linesWithoutSummaryLine.mkString("\n")

  Feature("Colour, unless `w` is among the output's formatting characters") {

    Scenario("An output without `w` is in colour") {
      Given("a run of StackSpec, whose test pops fails")
      When("the library consolidates it into an output without formatting characters")
      val output = outputAfter()(_.addRunOf(stackSpecRun))

      Then("the line of pops is red")
      output.colourMarkedOutput.treeLines should contain("      {red}- pops *** FAILED ***{reset}")
    }

    Scenario("An output with `w` has no colour") {
      Given("a run of StackSpec, whose test pops fails")
      When("the library consolidates it into an output with `w`")
      val output = outputAfter(FormattingCharacter.WithoutColour)(_.addRunOf(stackSpecRun))

      Then("no line, the summary line among them, carries an ANSI escape sequence")
      output.lines should not be empty
      all(output.lines) should not include "\u001b"
    }
  }

  Feature("Durations, only where `d` is among the output's formatting characters") {

    Scenario("With `d`, the line of each test, scope, suite and module with a duration ends with that duration") {
      Given("a run of StackSpec, whose suite, scope and tests have durations, in the module core.test, timed for 750 milliseconds")
      When("the library consolidates it into an output with `d`")
      val tree = treeWithDurations { consolidation =>
        consolidation.timeModule(module, Some(Instant.ofEpochMilli(2000L)), Some(Instant.ofEpochMilli(2750L)))
        consolidation.addRunOf(stackSpecRun)
      }

      Then("each line ends with a space and its node's duration in parentheses, as ScalaTest's `-oD` prints it")
      tree shouldBe
        """[core.test] (750 milliseconds)
          |  StackSpec: (1 second, 45 milliseconds)
          |    A stack (30 milliseconds)
          |      - pushes (12 milliseconds)
          |      - pops *** FAILED *** (7 milliseconds)""".stripExpectedMargin
    }

    Scenario("With `d`, a failed test's duration ends the test's own line, above the lines of its failure") {
      Given("a run of a suite whose test adds fails with a throwable, after 7 milliseconds")
      When("the library consolidates it into an output with `d`")
      val tree = treeWithDurations(
        _.addRunOf(
          runOfCalculatorSuite(
            """test "adds": TestStarting""",
            """test "adds": TestFailed(message: "2 did not equal 3", throwable: java.lang.IllegalStateException "2 did not equal 3", duration: 7)"""
          )
        )
      )

      Then("the duration ends the line of adds, and the throwable follows on its own line")
      tree should include("\n    - adds *** FAILED *** (7 milliseconds)\n      java.lang.IllegalStateException: 2 did not equal 3\n")
    }

    Scenario("With `d`, a duration takes the colour of the end of its line") {
      Given("a run of StackSpec")
      When("the library consolidates it into a coloured output with `d`")
      val output = outputAfter(FormattingCharacter.Durations)(_.addRunOf(stackSpecRun))

      Then("the duration of pushes is green, and that of pops red")
      output.colourMarkedOutput.treeLines should contain allOf (
        "      {green}- pushes (12 milliseconds){reset}",
        "      {red}- pops *** FAILED *** (7 milliseconds){reset}"
      )
    }

    Scenario("Without `d`, no line carries a duration") {
      Given("a run of StackSpec, whose suite, scope and tests have durations, in the module core.test, timed")
      When("the library consolidates it into an output without `d`")
      val output = outputAfter(FormattingCharacter.WithoutColour) { consolidation =>
        consolidation.timeModule(module, Some(Instant.ofEpochMilli(2000L)), Some(Instant.ofEpochMilli(2750L)))
        consolidation.addRunOf(stackSpecRun)
      }

      Then("each line is the node's line alone")
      output.linesWithoutSummaryLine shouldBe Vector(
        "[core.test]",
        "  StackSpec:",
        "    A stack",
        "      - pushes",
        "      - pops *** FAILED ***"
      )
    }

    Scenario("With `d`, a stopped run's line ends with the duration its RunStopped carries") {
      Given("a run that stopped, whose RunStopped carries a duration of 850 milliseconds")
      When("the library consolidates it into an output with `d`")
      val tree = treeWithDurations(_.addRunOf(stoppedRun))

      Then("the run's line ends with that duration")
      tree should include("\n  Run 1: (850 milliseconds)\n")
    }

    Scenario("With `d`, the root's line ends with the time from the consolidation's start to its end") {
      Given("a consolidation started at 1000 and ended at 4500, with a failure attached to the root")
      When("the library consolidates it into an output with `d`")
      val tree = treeWithDurations(_.addRootFailure("discovery failed"))

      Then("the root's line ends with 3500 milliseconds")
      tree should startWith("Consolidated tests: (3 seconds, 500 milliseconds)\n")
    }

    Scenario("With `d`, the line of a completed run with no output, and of the root with no failure or output, stay hidden") {
      Given("a completed run, whose RunCompleted carries a duration, and no failure or output attached to the root")
      When("the library consolidates it into an output with `d`")
      val tree = treeWithDurations(_.addRunOf(stackSpecRun))

      Then("neither the run's line nor the root's line is shown")
      tree should not include "Run 1:"
      tree should not include "Consolidated tests:"
    }

    Scenario("With `d`, the line of an ignored test, which has no duration, is unchanged") {
      Given("a run of CalculatorSuite, whose test adds is ignored")
      When("the library consolidates it into an output with `d`")
      val tree = treeWithDurations(
        _.addRunOf(runOfCalculatorSuite("""test "adds": TestIgnored"""))
      )

      Then("the line of the ignored test carries no duration")
      tree should include("\n    - adds !!! IGNORED !!!")
      tree should not include "!!! IGNORED !!! ("
    }

    Scenario("With `d`, the line of a module whose tests did not start, which has no duration, is unchanged") {
      Given("a module whose tests did not start, with its failure attached and no times")
      When("the library consolidates it into an output with `d`")
      val tree = treeWithDurations(_.addModuleFailure(module, "core.test failed to compile"))

      Then("the module's line carries no duration")
      tree should startWith("[core.test]\n")
    }

    Scenario("With `d`, the line of a module timed only from its start is unchanged") {
      Given("a module with a start time and no end time")
      When("the library consolidates it into an output with `d`")
      val tree = treeWithDurations { consolidation =>
        consolidation.timeModule(module, Some(Instant.ofEpochMilli(2000L)), None)
        consolidation.addRunOf(stackSpecRun)
      }

      Then("the module's line carries no duration")
      tree should startWith("[core.test]\n")
    }

    Scenario("With `d`, a suite and a test whose closing events carry no duration are unchanged") {
      Given("a run of a suite whose SuiteCompleted and TestSucceeded carry no duration, though they carry times")
      When("the library consolidates it into an output with `d`")
      val tree = treeWithDurations(
        _.addRunOf(
          TestRunPart.Events(
            """
            run started
            structure
              suite "CalculatorSuite", class "samples.CalculatorSuite"
                test "adds", label "- adds"
            suite "CalculatorSuite": SuiteStarting(timeStamp: 100)
            test "adds": TestStarting(timeStamp: 110)
            test "adds": TestSucceeded(timeStamp: 130)
            suite "CalculatorSuite": SuiteCompleted(timeStamp: 150)
            run ended completed
            """
          )
        )
      )

      Then("neither line carries a duration")
      tree shouldBe
        """[core.test]
          |  CalculatorSuite:
          |    - adds""".stripExpectedMargin
    }

    Scenario("With `d`, a scope and a test whose closing ScalaTest never reported carry no duration") {
      Given("a run that aborted inside the test adds, in the scope Calculator, after both opened")
      When("the library consolidates it into an output with `d`")
      val tree = treeWithDurations(
        _.addRunOf(
          TestRunPart.Events(
            """
            run started
            structure
              suite "CalculatorSpec", class "samples.CalculatorSpec"
                scope "Calculator", label "Calculator"
                  test "Calculator adds", label "- adds"
            suite "CalculatorSpec": SuiteStarting(timeStamp: 100)
            scope "Calculator": ScopeOpened(timeStamp: 110)
            test "Calculator adds": TestStarting(timeStamp: 120)
            run: RunAborted(message: "out of memory", timeStamp: 900)
            run ended aborted
            """
          )
        )
      )

      Then("the lines of the aborted scope and test carry no duration")
      tree should include("\n      Calculator *** ABORTED ***\n")
      tree should include("\n        - adds *** ABORTED ***\n")
    }
  }
}

private object HumanReadableFormattingSpec {

  val stackSpecRun: TestRunPart = TestRunPart.Events(
    """
    run started
    structure
      suite "StackSpec", class "samples.StackSpec"
        scope "A stack", label "A stack"
          test "A stack pushes", label "- pushes"
          test "A stack pops", label "- pops"
    suite "StackSpec": SuiteStarting(timeStamp: 100)
    scope "A stack": ScopeOpened(timeStamp: 110)
    test "A stack pushes": TestStarting(timeStamp: 115)
    test "A stack pushes": TestSucceeded(duration: 12, timeStamp: 127)
    test "A stack pops": TestStarting(timeStamp: 128)
    test "A stack pops": TestFailed(message: "the stack is empty", duration: 7, timeStamp: 135)
    scope "A stack": ScopeClosed(timeStamp: 140)
    suite "StackSpec": SuiteCompleted(duration: 1045, timeStamp: 1145)
    run: RunCompleted(duration: 1200)
    run ended completed
    """
  )

  val stoppedRun: TestRunPart = TestRunPart.Events(
    """
    run started
    structure
      suite "HaltSuite", class "samples.HaltSuite"
        test "halts", label "- halts"
    suite "HaltSuite": SuiteStarting
    test "halts": TestStarting
    test "halts": TestSucceeded
    suite "HaltSuite": SuiteCompleted
    run: RunStopped(duration: 850)
    run ended stopped
    """
  )
}
