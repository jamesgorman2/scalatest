package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.events.RunOutcome
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class FailedNodesInTheHumanReadableOutputSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with ConsolidatedRuns {

  private val pushesSucceeded: BuiltNode.Test = testNode("pushes", BuiltExecution.succeeded)

  private val stackSpecAborted: BuiltExecution = abortedByRuntimeException("database unreachable")

  private val stackSpecCompleted: BuiltExecution = BuiltExecution()

  private def stateOfStackSpec(execution: BuiltExecution): ConsolidatedTestResultState = stateOfRunHolding(suiteNode("StackSpec", execution)(pushesSucceeded))

  private def colouredTreeLinesOfStackSpec(execution: BuiltExecution): Vector[String] = humanReadableOutputOf(stateOfStackSpec(execution)).treeLines

  private def uncolouredLinesOfStackSpec(execution: BuiltExecution): Vector[String] =
    linesWrittenFrom(stateOfStackSpec(execution))(_.uncoloured).linesWithoutSummaryLine

  private def stackSpecHoldingAStack(suite: BuiltExecution, aStack: BuiltExecution): BuiltNode.Suite =
    suiteNode("StackSpec", suite)(scopeNode("A Stack", aStack)(pushesSucceeded, testNode("pops", BuiltExecution.succeeded)))

  private val stateWhereAStackAbortedWithItsRun: ConsolidatedTestResultState =
    stateOfRuns(runEndedAs(RunOutcome.Aborted)(stackSpecHoldingAStack(BuiltExecution.unclosed, BuiltExecution.unclosed)))

  private val stateWhereAStackClosed: ConsolidatedTestResultState = stateOfRunHolding(stackSpecHoldingAStack(BuiltExecution(), BuiltExecution()))

  private def lineReading(output: ColourMarkedOutput, text: String): String = {
    val lines = output.unindentedTreeLines.zip(output.plainTreeLines).collect { case (marked, plain) if plain.trim == text => marked }
    lines.headOption.getOrElse(fail(s"no line of the human-readable output reads `$text`"))
  }

  private def linesOfScopeAStack(state: ConsolidatedTestResultState): Vector[String] =
    plainLinesWith(OutputFilter.SucceededTests)(state).filter(_.startsWith("A Stack"))

  Feature("Failed nodes in the human-readable output") {
    Rule("A failed node's own lines are red where the human-readable output prints in colour") {
      // A node's own lines are its line and the lines that show its outcome, outcome message, throwable and any failure attached to it.
      // The root's line is "Consolidated tests:", a module's is like "[core.test]" and a run's is like "Run 1:".
      // A failed root or run does not make its line appear where the output would otherwise omit it.
      // Test output captured against a failed node keeps its colour.

      Scenario("The line of a failed suite is red") {
        Given("suite `StackSpec` has failed")
        And("test `pushes` of suite `StackSpec` has not failed")
        val state = stateOfStackSpec(stackSpecAborted)

        When("the consolidation writes the human-readable output in colour")
        val output = humanReadableOutputOf(state)

        Then("the line of suite `StackSpec` should be red")
        lineReading(output, "StackSpec:") shouldBe "{red}StackSpec:{reset}"
        But("the line of test `pushes` should not be red")
        lineReading(output, "- pushes") should not startWith "{red}"
      }

      Scenario("The info of a failed suite keeps its colour") {
        Given("suite `StackSpec` has failed")
        And("suite `StackSpec` sent the info `loading fixtures`")
        val loadingFixtures = providedInfo("loading fixtures")
        val stackSpecAbortedWithInfo = stackSpecAborted.withMessages(loadingFixtures)

        When("the consolidation writes the human-readable output in colour")
        val lines = colouredTreeLinesOfStackSpec(stackSpecAbortedWithInfo)

        Then("the info `loading fixtures` should be printed as it is for a suite that has not failed")
        val linesWhereStackSpecHasNotFailed = colouredTreeLinesOfStackSpec(stackSpecCompleted.withMessages(loadingFixtures))
        lineHolding(lines, "loading fixtures") shouldBe lineHolding(linesWhereStackSpecHasNotFailed, "loading fixtures")
      }

      Scenario("The line of a failed suite has no mark without colour") {
        Given("suite `StackSpec` has failed")

        When("the consolidation writes the human-readable output with the output formatting `w`")
        val lines = uncolouredLinesOfStackSpec(stackSpecAborted)

        Then("the line of suite `StackSpec` should be printed as it is for a suite that has not failed")
        val linesWhereStackSpecHasNotFailed = uncolouredLinesOfStackSpec(stackSpecCompleted)
        lineHolding(lines, "StackSpec") shouldBe lineHolding(linesWhereStackSpecHasNotFailed, "StackSpec")
      }
    }

    Rule("A scope that has failed is kept where output filters omit all its children") {
      // This rule covers only a scope that has at least one child scope or test.

      Scenario("A scope that has failed is kept where succeeded tests are omitted") {
        Given("scope `A Stack` of suite `StackSpec` has failed")
        And("every test in scope `A Stack` succeeded")
        val state = stateWhereAStackAbortedWithItsRun

        When("the consolidation writes the human-readable output with the output filter `c`")
        val lines = linesOfScopeAStack(state)

        Then("the output should show scope `A Stack`")
        lines should not be empty
      }

      Scenario("A scope that has not failed is omitted where succeeded tests are omitted") {
        Given("scope `A Stack` of suite `StackSpec` has not failed")
        And("every test in scope `A Stack` succeeded")
        val state = stateWhereAStackClosed

        When("the consolidation writes the human-readable output with the output filter `c`")
        val lines = linesOfScopeAStack(state)

        Then("the output should not show scope `A Stack`")
        lines shouldBe empty
      }
    }
  }
}
