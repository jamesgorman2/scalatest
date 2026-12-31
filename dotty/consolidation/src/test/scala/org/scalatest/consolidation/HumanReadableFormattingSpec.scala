package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.testresults.state.Attachments
import org.scalatest.events.RunOutcome
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableFormattingSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private final case class NodeDuration(node: String, millis: Long) {

    def row: Vector[String] = Vector(node, s"$millis milliseconds")
  }

  private val stackSpecTook = NodeDuration("suite StackSpec", 1045L)
  private val aStackTook = NodeDuration("scope A stack", 30L)
  private val pushesTook = NodeDuration("test pushes", 12L)
  private val popsTook = NodeDuration("test pops", 7L)

  private val stackSpecDurations: String =
    DataTable.of("node", "duration")(Vector(stackSpecTook, aStackTook, pushesTook, popsTook).map(_.row)*)

  private val stackSpecRun: BuiltRun = {
    val aStackOpenedAt = 110L
    builtRun(
      Vector(
        suiteNode("StackSpec", BuiltExecution().closedAfter(stackSpecTook.millis))(
          scopeNode("A stack", BuiltExecution().openedAt(aStackOpenedAt).closedWithoutDurationAt(aStackOpenedAt + aStackTook.millis))(
            testNode("pushes", BuiltExecution.succeeded.closedAfter(pushesTook.millis)),
            testNode("pops", endedByFailure("""TestFailed(message: "the stack is empty")""").closedAfter(popsTook.millis))
          )
        )
      ),
      closing = Vector(runCompletedAfter(1200L))
    )
  }

  private val moduleWithStackSpecRun: BuiltModule = moduleWithRunOf(stackSpecRun)

  private val timedModuleWithStackSpecRun: BuiltModule = moduleWithStackSpecRun.copy(startedAt = Some(2000L), endedAt = Some(2750L))

  private def stackSpecRunWrittenWith(outputFormattings: OutputFormatting*): HumanReadableLines =
    linesWrittenFrom(consolidationOf(Vector(moduleWithStackSpecRun)))(_.withFormatting(outputFormattings*))

  private def outputWithDurationsOf(module: BuiltModule): ColourMarkedOutput = outputOfModule(module, showsDurations = true)

  private def treeLinesWithDurations(module: BuiltModule): Vector[String] = outputWithDurationsOf(module).plainTreeLines.map(_.trim)

  private def moduleWithRunOf(run: BuiltRun): BuiltModule = builtModule(Vector(run))

  private def moduleWithRunHolding(suite: BuiltNode.Suite): BuiltModule = moduleWithRunOf(runHolding(suite))

  private def calculatorSuiteWith(addsExecution: BuiltExecution, suiteExecution: BuiltExecution = BuiltExecution()): BuiltNode.Suite =
    suiteNode("CalculatorSuite", suiteExecution)(testNode("adds", addsExecution))

  private def givenTheTimedModuleCoreTestAndAStackSpecRun(): Unit = {
    Given("the module core.test, started at 2000 and ended at 2750 milliseconds after the epoch")
    And(s"a run of StackSpec, whose nodes took these durations:\n$stackSpecDurations")
  }

  private final case class EndedRun(outcomeName: String, closingEvent: String, endedAs: RunOutcome, closingEventFields: String) {

    def closing: String = s"$closingEvent($closingEventFields)"
  }

  private val endedRunsWithADuration = Vector(
    EndedRun("stopped", "RunStopped", RunOutcome.Stopped, "duration: 850"),
    EndedRun("aborted", "RunAborted", RunOutcome.Aborted, """message: "out of memory", duration: 850""")
  )

  private final case class NodeWithoutADuration(kind: String, name: String, line: String)

  private final case class NodeClosedWithoutADuration(node: NodeWithoutADuration, startingEvent: String, closingEvent: String, startedAt: Long, closedAt: Long) {

    def timeStamps: String =
      DataTable.of("event", "time stamp")(Vector(startingEvent, s"$startedAt milliseconds"), Vector(closingEvent, s"$closedAt milliseconds"))

    def timed(execution: BuiltExecution): BuiltExecution = execution.openedAt(startedAt).closedWithoutDurationAt(closedAt)
  }

  private val calculatorSuiteClosedWithoutADuration =
    NodeClosedWithoutADuration(NodeWithoutADuration("suite", "CalculatorSuite", "CalculatorSuite:"), "SuiteStarting", "SuiteCompleted", 100L, 150L)

  private val addsClosedWithoutADuration =
    NodeClosedWithoutADuration(NodeWithoutADuration("test", "adds", "- adds"), "TestStarting", "TestSucceeded", 110L, 130L)

  private val nodesWhoseClosingEventCarriesNoDuration = Vector(calculatorSuiteClosedWithoutADuration, addsClosedWithoutADuration)

  private val calculatorSuiteWithoutDurations: BuiltNode.Suite =
    calculatorSuiteWith(
      addsExecution = addsClosedWithoutADuration.timed(BuiltExecution.succeeded),
      suiteExecution = calculatorSuiteClosedWithoutADuration.timed(BuiltExecution())
    )

  private val nodesNeverClosed = Vector(
    NodeWithoutADuration("scope", "Calculator", "Calculator *** ABORTED *** (incomplete)"),
    NodeWithoutADuration("test", "adds", "- adds *** ABORTED *** (incomplete)")
  )

  private val moduleWithRunAbortedInsideATest: BuiltModule = {
    def openedAtAndNeverClosed(millis: Long): BuiltExecution = BuiltExecution.unclosed.openedAt(millis)
    val calculatorSpec = suiteNode("CalculatorSpec", openedAtAndNeverClosed(100L))(
      scopeNode("Calculator", openedAtAndNeverClosed(110L))(testNode("adds", openedAtAndNeverClosed(120L)))
    )
    moduleWithRunOf(
      builtRun(
        Vector(calculatorSpec),
        ending = Some(RunOutcome.Aborted),
        closing = Vector(runEventWritten("""RunAborted(message: "out of memory", timeStamp: 900)"""))
      )
    )
  }

  Feature("Colour, unless the output has the output formatting `w`") {

    Scenario("An output without `w` is in colour") {
      Given("a run of StackSpec, whose test pops fails")
      When("the library consolidates it into an output without output formattings")
      val output = stackSpecRunWrittenWith()

      Then("the line `- pops *** FAILED ***` is red")
      output.colourMarkedOutput.unindentedTreeLines should contain("{red}- pops *** FAILED ***{reset}")
    }

    Scenario("An output with `w` has no colour") {
      Given("a run of StackSpec, whose test pops fails")
      When("the library consolidates it into an output with `w`")
      val output = stackSpecRunWrittenWith(OutputFormatting.WithoutColour)

      Then("no line, including the summary line, carries an ANSI escape sequence")
      shouldHoldALine(output.lines)
      all(output.lines) should not include "\u001b"
    }
  }

  Feature("Durations, only where the output has the output formatting `d`") {

    Scenario("With `d`, the line of each test, scope, suite and module with a duration ends with that duration") {
      givenTheTimedModuleCoreTestAndAStackSpecRun()
      When("the library consolidates them into an output with `d`")
      val output = outputWithDurationsOf(timedModuleWithStackSpecRun)

      Then("each line ends with a space and its node's duration in parentheses")
      output.plainTree shouldBe
        """[core.test] (750 milliseconds)
          |  StackSpec: (1 second, 45 milliseconds)
          |    A stack (30 milliseconds)
          |      - pushes (12 milliseconds)
          |      - pops *** FAILED *** (7 milliseconds)""".stripExpectedMargin
    }

    Scenario("With `d`, a failed test's duration ends the test's own line, above the lines of its failure") {
      Given("a run of CalculatorSuite, whose test adds failed after 7 milliseconds")
      And("the failure carries the throwable java.lang.IllegalStateException: 2 did not equal 3")
      val adds = endedByFailure("""TestFailed(message: "2 did not equal 3", throwable: java.lang.IllegalStateException "2 did not equal 3")""").closedAfter(7L)

      When("the library consolidates it into an output with `d`")
      val tree = outputWithDurationsOf(moduleWithRunHolding(calculatorSuiteWith(adds))).plainTree

      Then("the line of adds is `- adds *** FAILED *** (7 milliseconds)`")
      And("the throwable's line `java.lang.IllegalStateException: 2 did not equal 3` follows it")
      tree should include("\n    - adds *** FAILED *** (7 milliseconds)\n      java.lang.IllegalStateException: 2 did not equal 3\n")
    }

    Scenario("With `d`, a duration takes the colour of the end of its line") {
      Given("a run of StackSpec, whose test pushes succeeded after 12 milliseconds")
      And("the test pops failed after 7 milliseconds")
      When("the library consolidates it into a coloured output with `d`")
      val output = outputWithDurationsOf(moduleWithStackSpecRun)

      Then("the line `- pushes (12 milliseconds)`, duration included, is green")
      output.unindentedTreeLines should contain("{green}- pushes (12 milliseconds){reset}")
      And("the line `- pops *** FAILED *** (7 milliseconds)`, duration included, is red")
      output.unindentedTreeLines should contain("{red}- pops *** FAILED *** (7 milliseconds){reset}")
    }

    Scenario("Without `d`, no line carries a duration") {
      givenTheTimedModuleCoreTestAndAStackSpecRun()
      When("the library consolidates them into an output without `d`")
      val lines = outputOfModule(timedModuleWithStackSpecRun).plainTreeLines.map(_.trim)

      Then("the line of pushes is `- pushes`")
      lines should contain("- pushes")
      And("no line ends with a duration in parentheses")
      all(lines) should not endWith "milliseconds)"
    }

    for (ended <- endedRunsWithADuration) {
      Scenario(s"With `d`, the line of a run that has the outcome ${ended.outcomeName} ends with the duration its ${ended.closingEvent} carries") {
        Given(s"a run has the outcome ${ended.outcomeName}")
        And(s"the run's ${ended.closingEvent} carries a duration of 850 milliseconds")
        val run = builtRun(
          Vector(calculatorSuiteWith(BuiltExecution.succeeded)),
          ending = Some(ended.endedAs),
          closing = Vector(runEventWritten(ended.closing))
        )

        When("the library consolidates it into an output with `d`")
        val lines = treeLinesWithDurations(moduleWithRunOf(run))

        Then("the run's line is `Run 1: (850 milliseconds)`")
        lines should contain("Run 1: (850 milliseconds)")
      }
    }

    Scenario("With `d`, the root's line ends with the time from the consolidation's start to its end") {
      Given("a consolidation started at 1000 milliseconds after the epoch")
      And("a failure attached to the root")
      val state = consolidationOf(
        modules = Vector.empty,
        attachments = Attachments(Vector("discovery failed"), Vector.empty),
        startedAt = 1000L,
        endedAt = Some(4500L)
      )

      When("the consolidation ends at 4500 milliseconds after the epoch, into an output with `d`")
      val output = humanReadableOutputOf(state, showsDurations = true)

      Then("the root's line is `Consolidated tests: (3 seconds, 500 milliseconds)`")
      output.plainTreeLines.headOption shouldBe Some("Consolidated tests: (3 seconds, 500 milliseconds)")
    }

    Scenario("With `d`, a completed run with no output shows no line") {
      Given("a run of StackSpec, whose RunCompleted carries a duration of 1200 milliseconds")
      And("no output attached to the run")
      When("the library consolidates it into an output with `d`")
      val lines = treeLinesWithDurations(moduleWithStackSpecRun)

      Then("no line starts `Run 1:`")
      shouldHoldALine(lines)
      all(lines) should not startWith "Run 1:"
    }

    Scenario("With `d`, a root with nothing attached shows no line") {
      Given("a consolidation started at 1000 milliseconds after the epoch")
      And("a run of StackSpec, with no failure or output attached to the root")
      And("the module core.test ended at 4500 milliseconds after the epoch")
      val module = moduleWithStackSpecRun.copy(endedAt = Some(4500L))

      When("the consolidation ends at 4500 milliseconds after the epoch, into an output with `d`")
      val state = consolidationOf(Vector(module), startedAt = 1000L, endedAt = Some(4500L))
      val lines = humanReadableOutputOf(state, showsDurations = true).plainTreeLines.map(_.trim)

      Then("no line starts `Consolidated tests:`")
      shouldHoldALine(lines)
      all(lines) should not startWith "Consolidated tests:"
    }

    Scenario("With `d`, the line of an ignored test carries no duration") {
      Given("a run of CalculatorSuite, whose test adds is ignored")
      When("the library consolidates it into an output with `d`")
      val lines = treeLinesWithDurations(moduleWithRunHolding(calculatorSuiteWith(BuiltExecution.endedBy("TestIgnored").closedWithoutDurationAt(0L))))

      Then("the line of adds is `- adds !!! IGNORED !!!`")
      lines should contain("- adds !!! IGNORED !!!")
    }

    Scenario("With `d`, the line of a module whose tests did not start carries no duration") {
      Given("the module core.test, whose tests did not start")
      And("the module was neither started nor ended")
      And("the failure `core.test failed to compile`, attached to the module")
      val failedModule = builtModule(runs = Vector.empty, attachments = Attachments(Vector("core.test failed to compile"), Vector.empty))

      When("the library consolidates it into an output with `d`")
      val lines = treeLinesWithDurations(failedModule)

      Then("the module's line is `[core.test]`")
      lines.headOption shouldBe Some("[core.test]")
    }

    Scenario("With `d`, the line of a module started but not ended is unchanged") {
      Given("the module core.test, started at 2000 milliseconds after the epoch")
      And("the module was not ended")
      val startedModule = moduleWithStackSpecRun.copy(startedAt = Some(2000L))

      When("the library consolidates it into an output with `d`")
      val lines = treeLinesWithDurations(startedModule)

      Then("the module's line is `[core.test]`")
      lines.headOption shouldBe Some("[core.test]")
    }

    for (closed <- nodesWhoseClosingEventCarriesNoDuration) {
      Scenario(s"With `d`, the line of a ${closed.node.kind} whose closing event carries no duration is unchanged") {
        Given(s"a run of CalculatorSuite, whose ${closed.closingEvent} for the ${closed.node.kind} ${closed.node.name} carries no duration")
        And(s"the ${closed.node.kind}'s events carry these time stamps:\n${closed.timeStamps}")
        When("the library consolidates it into an output with `d`")
        val lines = treeLinesWithDurations(moduleWithRunHolding(calculatorSuiteWithoutDurations))

        Then(s"the line of the ${closed.node.kind} ${closed.node.name} is `${closed.node.line}`")
        lines should contain(closed.node.line)
      }
    }

    for (node <- nodesNeverClosed) {
      Scenario(s"With `d`, a ${node.kind} with no reported closing event has no duration on its line") {
        Given(s"a run of CalculatorSpec, whose ${node.kind} ${node.name} opened")
        And(s"the run aborted before the ${node.kind} ${node.name} closed")
        When("the library consolidates it into an output with `d`")
        val lines = treeLinesWithDurations(moduleWithRunAbortedInsideATest)

        Then(s"the line of the ${node.kind} ${node.name} is `${node.line}`")
        lines should contain(node.line)
      }
    }
  }
}
