package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class FailedNodesSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private val popsInStackSpec: String = """test "pops", label "- pops""""

  private val stackSpecCompleted: String = """suite "StackSpec": SuiteCompleted"""

  private def addRunOfStackSpec(consolidation: Consolidation, nodes: String, events: String*): Unit =
    consolidation.addRunOf(TestRunPart.Events(completedRunOf(eventLogOfStartedSuite("StackSpec", nodes, events*))))

  private def whenTheConsolidationEnds(consolidation: Consolidation): ConsolidatedRoot = {
    When("the consolidation ends")
    consolidation.rootAfterEndingInto()
  }

  private def yesOrNo(answer: Boolean): String = if (answer) "yes" else "no"

  private final case class TestOutcomeExample(outcome: String, closingEvent: String, failed: Boolean)

  Feature("Failed nodes") {
    info("Each node of the consolidated output is the root, a module, a run, a suite, a scope or a test.")
    info("A node fails only where it has a failing outcome, has an error attached, or has a failed child.")
    info(
      "Whether a node failed is a yes-or-no fact about the node, separate from its outcome: a suite that completed has no outcome and can still have failed."
    )

    info("Rule: A node with a failing outcome fails")
    info("A failing outcome is any outcome other than succeeded, ignored or pending.")

    info("Examples: A failing outcome and an outcome that is not failing")
    Vector(
      TestOutcomeExample(outcome = "canceled", closingEvent = "TestCanceled", failed = true),
      TestOutcomeExample(outcome = "pending", closingEvent = "TestPending", failed = false)
    ).foreach { example =>
      Scenario(s"Whether a test failed follows from whether its outcome is a failing outcome: ${example.outcome}") {
        val consolidation = started()
        Given(s"test `pops` of suite `StackSpec` in `core.test` ended ${example.outcome}")
        addRunOfStackSpec(consolidation, popsInStackSpec, """test "pops": TestStarting""", s"""test "pops": ${example.closingEvent}""", stackSpecCompleted)

        val root = whenTheConsolidationEnds(consolidation)

        Then(s"whether test `pops` failed should be ${yesOrNo(example.failed)}")
        root.nodeNamed("pops").failed shouldBe example.failed
      }
    }

    info("Rule: A node to which an error is attached fails")
    info("Errors, such as a module's compilation error, are attached only to the root and to modules.")
    info("A message that carries an exception is not an error attached to its node.")

    Scenario("A module to which a compilation error is attached has failed") {
      val consolidation = started()
      Given("a compilation error is attached to `core.test`")
      consolidation.addModuleFailure(module, "core.test.compile failed")

      val root = whenTheConsolidationEnds(consolidation)

      Then("`core.test` should have failed")
      root.coreTest.failed shouldBe true
    }

    Scenario("A suite whose alert carries an exception has not failed") {
      val consolidation = started()
      Given("suite `StackSpec` completed")
      And("every test of suite `StackSpec` succeeded")
      val popsSucceeded = Vector("""test "pops": TestStarting""", """test "pops": TestSucceeded""")
      And("suite `StackSpec` sent an alert carrying an exception")
      val alertCarryingAnException = """suite "StackSpec": AlertProvided(message: "slow", throwable: java.lang.IllegalStateException "late")"""
      addRunOfStackSpec(consolidation, popsInStackSpec, (popsSucceeded :+ alertCarryingAnException :+ stackSpecCompleted)*)

      val root = whenTheConsolidationEnds(consolidation)

      Then("suite `StackSpec` should not have failed")
      root.nodeNamed("StackSpec").failed shouldBe false
    }

    info("Rule: A node with a failed child fails")
    info("A node's outcome does not change when one of its children fails.")

    Scenario("A failed test fails every node above it") {
      val consolidation = started()
      Given("test `pops` in scope `A Stack` of suite `StackSpec`, in run 1 of `core.test`, failed")
      val popsInAStack =
        """
        scope "A Stack", label "A Stack"
          test "pops", label "- pops"
        """
      val popsFailed =
        Vector("""scope "A Stack": ScopeOpened""", """test "pops": TestStarting""", """test "pops": TestFailed""", """scope "A Stack": ScopeClosed""")
      And("suite `StackSpec` completed")
      addRunOfStackSpec(consolidation, popsInAStack, (popsFailed :+ stackSpecCompleted)*)

      val root = whenTheConsolidationEnds(consolidation)

      val nodesThatFailed = Vector(
        "scope `A Stack`" -> root.nodeNamed("A Stack").failed,
        "suite `StackSpec`" -> root.nodeNamed("StackSpec").failed,
        "run 1" -> root.onlyRunOfCoreTest.failed,
        "`core.test`" -> root.coreTest.failed,
        "the root" -> root.failed
      )
      Then(s"each of these nodes should have failed:\n${DataTable.of("node")(nodesThatFailed.map((node, _) => Vector(node))*)}")
      nodesThatFailed.filterNot((_, failed) => failed).map((node, _) => node) shouldBe empty
      info("But suite `StackSpec` should have no outcome")
      root.nodeNamed("StackSpec").execution.outcome shouldBe None
    }
  }
}
