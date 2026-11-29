package org.scalatest.consolidation

import java.time.Instant
import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableFormattingSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  import HumanReadableFormattingSpec.*

  private def timedOutputAfter(formattingCharacters: FormattingCharacter*)(act: Consolidation => Unit): OutputSink =
    outputAfter(formattingCharacters, Some(Instant.ofEpochMilli(1000L)), Some(Instant.ofEpochMilli(4500L)))(act)

  private def treeWithDurations(act: Consolidation => Unit): String =
    timedOutputAfter(FormattingCharacter.WithoutColour, FormattingCharacter.Durations)(act).linesWithoutSummaryLine.mkString("\n")

  private def trimmedLinesWithDurations(act: Consolidation => Unit): Vector[String] =
    treeWithDurations(act).linesIterator.map(_.trim).toVector

  private def timedModuleWithStackSpecRun(consolidation: Consolidation): Unit = {
    consolidation.timeModule(module, Some(Instant.ofEpochMilli(2000L)), Some(Instant.ofEpochMilli(2750L)))
    consolidation.addRunOf(stackSpecRun)
  }

  private final case class EndedRun(description: String, closingEvent: String, eventLog: TestRunPart)

  private val endedRunsWithADuration = Vector(
    EndedRun("a stopped run", "RunStopped", stoppedRun),
    EndedRun("an aborted run", "RunAborted", abortedRun)
  )

  private final case class NodeWithoutADuration(kind: String, name: String, line: String)

  private val nodesWhoseClosingEventCarriesNoDuration = Vector(
    NodeWithoutADuration("suite", "CalculatorSuite", "CalculatorSuite:"),
    NodeWithoutADuration("test", "adds", "- adds")
  )

  private val nodesNeverClosed = Vector(
    NodeWithoutADuration("scope", "Calculator", "Calculator *** ABORTED ***"),
    NodeWithoutADuration("test", "adds", "- adds *** ABORTED ***")
  )

  Feature("Colour, unless `w` is among the output's formatting characters") {

    Scenario("An output without `w` is in colour") {
      Given("a run of StackSpec, whose test pops fails")
      When("the library consolidates it into an output without formatting characters")
      val output = timedOutputAfter()(_.addRunOf(stackSpecRun))

      Then("the line `- pops *** FAILED ***` is red")
      output.colourMarkedOutput.treeLines should contain("      {red}- pops *** FAILED ***{reset}")
    }

    Scenario("An output with `w` has no colour") {
      Given("a run of StackSpec, whose test pops fails")
      When("the library consolidates it into an output with `w`")
      val output = timedOutputAfter(FormattingCharacter.WithoutColour)(_.addRunOf(stackSpecRun))

      Then("no line, including the summary line, carries an ANSI escape sequence")
      output.lines should not be empty
      all(output.lines) should not include "\u001b"
    }
  }

  Feature("Durations, only where `d` is among the output's formatting characters") {

    Scenario("With `d`, the line of each test, scope, suite and module with a duration ends with that duration") {
      Given("the module core.test, timed for 750 milliseconds")
      And("a run of StackSpec, whose suite took 1045 milliseconds")
      And("the scope A stack took 30 milliseconds, the test pushes 12 milliseconds and the test pops 7 milliseconds")
      When("the library consolidates them into an output with `d`")
      val tree = treeWithDurations(timedModuleWithStackSpecRun)

      Then("each line ends with a space and its node's duration in parentheses, as ScalaTest's `-oD` prints it")
      tree shouldBe
        """[core.test] (750 milliseconds)
          |  StackSpec: (1 second, 45 milliseconds)
          |    A stack (30 milliseconds)
          |      - pushes (12 milliseconds)
          |      - pops *** FAILED *** (7 milliseconds)""".stripExpectedMargin
    }

    Scenario("With `d`, a failed test's duration ends the test's own line, above the lines of its failure") {
      Given("a run of CalculatorSuite, whose test adds failed after 7 milliseconds")
      And("the failure carries the throwable java.lang.IllegalStateException: 2 did not equal 3")
      When("the library consolidates it into an output with `d`")
      val tree = treeWithDurations(
        _.addRunOf(
          runOfCalculatorSuite(
            """test "adds": TestStarting""",
            """test "adds": TestFailed(message: "2 did not equal 3", throwable: java.lang.IllegalStateException "2 did not equal 3", duration: 7)"""
          )
        )
      )

      Then("the line of adds is `- adds *** FAILED *** (7 milliseconds)`")
      And("the throwable's line `java.lang.IllegalStateException: 2 did not equal 3` follows it")
      tree should include("\n    - adds *** FAILED *** (7 milliseconds)\n      java.lang.IllegalStateException: 2 did not equal 3\n")
    }

    Scenario("With `d`, a duration takes the colour of the end of its line") {
      Given("a run of StackSpec, whose test pushes succeeded after 12 milliseconds")
      And("the test pops failed after 7 milliseconds")
      When("the library consolidates it into a coloured output with `d`")
      val output = timedOutputAfter(FormattingCharacter.Durations)(_.addRunOf(stackSpecRun))

      Then("the line `- pushes (12 milliseconds)`, duration included, is green")
      output.colourMarkedOutput.treeLines should contain("      {green}- pushes (12 milliseconds){reset}")
      And("the line `- pops *** FAILED *** (7 milliseconds)`, duration included, is red")
      output.colourMarkedOutput.treeLines should contain("      {red}- pops *** FAILED *** (7 milliseconds){reset}")
    }

    Scenario("Without `d`, no line carries a duration") {
      Given("the module core.test, timed for 750 milliseconds")
      And("a run of StackSpec, whose suite, scope and tests have durations")
      When("the library consolidates them into an output without `d`")
      val output = timedOutputAfter(FormattingCharacter.WithoutColour)(timedModuleWithStackSpecRun)

      Then("each line is the node's line alone")
      output.linesWithoutSummaryLine shouldBe Vector(
        "[core.test]",
        "  StackSpec:",
        "    A stack",
        "      - pushes",
        "      - pops *** FAILED ***"
      )
    }

    for (ended <- endedRunsWithADuration) {
      Scenario(s"With `d`, ${ended.description}'s line ends with the duration its ${ended.closingEvent} carries") {
        Given(s"${ended.description}, whose ${ended.closingEvent} carries a duration of 850 milliseconds")
        When("the library consolidates it into an output with `d`")
        val tree = treeWithDurations(_.addRunOf(ended.eventLog))

        Then("the run's line is `Run 1: (850 milliseconds)`")
        tree should include("\n  Run 1: (850 milliseconds)\n")
      }
    }

    Scenario("With `d`, the root's line ends with the time from the consolidation's start to its end") {
      Given("a consolidation started at 1000 milliseconds after the epoch")
      And("a failure attached to the root")
      When("the consolidation ends at 4500 milliseconds after the epoch, into an output with `d`")
      val tree = treeWithDurations(_.addRootFailure("discovery failed"))

      Then("the root's line is `Consolidated tests: (3 seconds, 500 milliseconds)`")
      tree should startWith("Consolidated tests: (3 seconds, 500 milliseconds)\n")
    }

    Scenario("With `d`, a completed run with no output shows no line") {
      Given("a run of StackSpec, whose RunCompleted carries a duration of 1200 milliseconds")
      And("no output attached to the run")
      When("the library consolidates it into an output with `d`")
      val tree = treeWithDurations(_.addRunOf(stackSpecRun))

      Then("no line starts `Run 1:`")
      tree should not include "Run 1:"
    }

    Scenario("With `d`, a root with no failure or output shows no line") {
      Given("a consolidation started at 1000 milliseconds after the epoch")
      And("a run of StackSpec, with no failure or output attached to the root")
      When("the consolidation ends at 4500 milliseconds after the epoch, into an output with `d`")
      val tree = treeWithDurations(_.addRunOf(stackSpecRun))

      Then("no line starts `Consolidated tests:`")
      tree should not include "Consolidated tests:"
    }

    Scenario("With `d`, the line of an ignored test carries no duration") {
      Given("a run of CalculatorSuite, whose test adds is ignored")
      When("the library consolidates it into an output with `d`")
      val lines = trimmedLinesWithDurations(_.addRunOf(runOfCalculatorSuite("""test "adds": TestIgnored""")))

      Then("the line of adds is `- adds !!! IGNORED !!!`")
      lines should contain("- adds !!! IGNORED !!!")
    }

    Scenario("With `d`, the line of a module whose tests did not start carries no duration") {
      Given("the module core.test, whose tests did not start and which has no times")
      And("the failure core.test failed to compile, attached to the module")
      When("the library consolidates it into an output with `d`")
      val tree = treeWithDurations(_.addModuleFailure(module, "core.test failed to compile"))

      Then("the module's line is `[core.test]`")
      tree should startWith("[core.test]\n")
    }

    Scenario("With `d`, the line of a module timed only from its start is unchanged") {
      Given("the module core.test, whose tests started at 2000 milliseconds after the epoch")
      And("the module has no end time")
      When("the library consolidates it into an output with `d`")
      val tree = treeWithDurations { consolidation =>
        consolidation.timeModule(module, Some(Instant.ofEpochMilli(2000L)), None)
        consolidation.addRunOf(stackSpecRun)
      }

      Then("the module's line is `[core.test]`")
      tree should startWith("[core.test]\n")
    }

    for (node <- nodesWhoseClosingEventCarriesNoDuration) {
      Scenario(s"With `d`, the line of a ${node.kind} whose closing event carries no duration is unchanged") {
        Given("a run of CalculatorSuite, whose SuiteCompleted and TestSucceeded carry no duration")
        And("its SuiteStarting, TestStarting, TestSucceeded and SuiteCompleted carry the time stamps 100, 110, 130 and 150 milliseconds")
        When("the library consolidates it into an output with `d`")
        val lines = trimmedLinesWithDurations(_.addRunOf(calculatorSuiteRunWithoutDurations))

        Then(s"the line of the ${node.kind} ${node.name} is `${node.line}`")
        lines should contain(node.line)
      }
    }

    for (node <- nodesNeverClosed) {
      Scenario(s"With `d`, the line of a ${node.kind} whose closing event ScalaTest never reported carries no duration") {
        Given("a run of CalculatorSpec, whose scope Calculator and test adds opened")
        And("the run aborted before either closed")
        When("the library consolidates it into an output with `d`")
        val lines = trimmedLinesWithDurations(_.addRunOf(runAbortedInsideATest))

        Then(s"the line of the ${node.kind} ${node.name} is `${node.line}`")
        lines should contain(node.line)
      }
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

  private def haltSuiteRunEndingWith(closingEvent: String, ended: String): TestRunPart =
    TestRunPart.Events(
      s"""
      run started
      structure
        suite "HaltSuite", class "samples.HaltSuite"
          test "halts", label "- halts"
      suite "HaltSuite": SuiteStarting
      test "halts": TestStarting
      test "halts": TestSucceeded
      suite "HaltSuite": SuiteCompleted
      $closingEvent
      run ended $ended
      """
    )

  val stoppedRun: TestRunPart = haltSuiteRunEndingWith("run: RunStopped(duration: 850)", "stopped")

  val abortedRun: TestRunPart = haltSuiteRunEndingWith("""run: RunAborted(message: "out of memory", duration: 850)""", "aborted")

  val calculatorSuiteRunWithoutDurations: TestRunPart = TestRunPart.Events(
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

  val runAbortedInsideATest: TestRunPart = TestRunPart.Events(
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
}
