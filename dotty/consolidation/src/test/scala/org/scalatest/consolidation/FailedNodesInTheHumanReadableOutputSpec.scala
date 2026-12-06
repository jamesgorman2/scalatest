package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.RunOutcome
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class FailedNodesInTheHumanReadableOutputSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private val pushesSucceeded: BuiltNode.Test = testNode("pushes", BuiltExecution.succeeded)

  private val stackSpecAborted: BuiltExecution = abortedByRuntimeException("database unreachable")

  private val stackSpecCompleted: BuiltExecution = BuiltExecution()

  private def rootOfStackSpec(execution: BuiltExecution): ConsolidatedRoot = rootOfRunHolding(suiteNode("StackSpec", execution)(pushesSucceeded))

  private def colouredTreeLinesOfStackSpec(execution: BuiltExecution): Vector[String] = humanReadableOutputOf(rootOfStackSpec(execution)).treeLines

  private def uncolouredLinesOfStackSpec(execution: BuiltExecution): Vector[String] =
    linesWrittenFrom(rootOfStackSpec(execution))(_.uncoloured).linesWithoutSummaryLine

  private def stackSpecHoldingAStack(suite: BuiltExecution, aStack: BuiltExecution): BuiltNode.Suite =
    suiteNode("StackSpec", suite)(scopeNode("A Stack", aStack)(pushesSucceeded, testNode("pops", BuiltExecution.succeeded)))

  private val rootWhereAStackAbortedWithItsRun: ConsolidatedRoot =
    rootOfRuns(runEndedAs(RunOutcome.Aborted)(stackSpecHoldingAStack(BuiltExecution.aborted, BuiltExecution.aborted)))

  private val rootWhereAStackClosed: ConsolidatedRoot = rootOfRunHolding(stackSpecHoldingAStack(BuiltExecution(), BuiltExecution()))

  private def lineReading(output: ColourMarkedOutput, text: String): String = {
    val lines = output.unindentedTreeLines.zip(output.plainTreeLines).collect { case (marked, plain) if plain.trim == text => marked }
    lines.headOption.getOrElse(fail(s"no line of the human-readable output reads `$text`"))
  }

  private def lineHolding(lines: Vector[String], text: String): String =
    lines.find(_.contains(text)).getOrElse(fail(s"no line of the human-readable output holds `$text`"))

  private def linesOfScopeAStack(root: ConsolidatedRoot): Vector[String] =
    plainLinesUnder(FilteringCharacter.SucceededTests)(root).filter(_.startsWith("A Stack"))

  Feature("Failed nodes in the human-readable output") {
    info(
      "The human-readable output marks a failed node by the colour of its own lines, and keeps a failed scope whose child scopes and tests are all omitted."
    )
    info("The human-readable output prints in colour unless the formatting character `w` is given.")

    info("Rule: A failed node's own lines are red where the human-readable output prints in colour")
    info(
      "A node's own lines are the node's line, the lines of its closing event's throwable, and the lines that show the node's outcome, its outcome message and any failure attached to it."
    )
    info("A node's line is:")
    info("- `Consolidated tests:` for the root;")
    info("- `[core.test]` for a module;")
    info("- `Run 1:` for a run; and")
    info("- the line that shows a suite's, scope's or test's label or name, for that suite, scope or test.")
    info("Failing does not make the human-readable output show the root's line or a run's line where the output would not otherwise show that line.")
    info("A failed node's messages, such as an info, and the test output captured against it, are printed as they are for a node that has not failed.")
    info("With the formatting character `w`, a failed node's lines are printed as they are for a node that has not failed.")

    Scenario("The line of a failed suite is red") {
      Given("suite `StackSpec` has failed")
      And("test `pushes` of suite `StackSpec` has not failed")
      val root = rootOfStackSpec(stackSpecAborted)

      When("the consolidation writes the human-readable output in colour")
      val output = humanReadableOutputOf(root)

      Then("the line of suite `StackSpec` should be red")
      lineReading(output, "StackSpec:") shouldBe "{red}StackSpec:{reset}"
      info("But the line of test `pushes` should not be red")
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

      When("the consolidation writes the human-readable output with the formatting character `w`")
      val lines = uncolouredLinesOfStackSpec(stackSpecAborted)

      Then("the line of suite `StackSpec` should be printed as it is for a suite that has not failed")
      val linesWhereStackSpecHasNotFailed = uncolouredLinesOfStackSpec(stackSpecCompleted)
      lineHolding(lines, "StackSpec") shouldBe lineHolding(linesWhereStackSpecHasNotFailed, "StackSpec")
    }

    info("Rule: A scope that has failed is kept where filtering characters omit all its children")
    info(
      "A scope that has at least one child scope or test, and whose child scopes and tests are all omitted, is omitted where, and only where, the scope has not failed."
    )

    Scenario("A scope that has failed is kept where succeeded tests are omitted") {
      Given("scope `A Stack` of suite `StackSpec` has failed")
      And("every test in scope `A Stack` succeeded")
      val root = rootWhereAStackAbortedWithItsRun

      When("the consolidation writes the human-readable output with the filtering character `c`")
      val lines = linesOfScopeAStack(root)

      Then("the output should show scope `A Stack`")
      lines should not be empty
    }

    Scenario("A scope that has not failed is omitted where succeeded tests are omitted") {
      Given("scope `A Stack` of suite `StackSpec` has not failed")
      And("every test in scope `A Stack` succeeded")
      val root = rootWhereAStackClosed

      When("the consolidation writes the human-readable output with the filtering character `c`")
      val lines = linesOfScopeAStack(root)

      Then("the output should not show scope `A Stack`")
      lines shouldBe empty
    }
  }
}
