package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class FailedNodesSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with ConsolidatedRuns {

  private val stackSpecCompleted: String = """suite "StackSpec": SuiteCompleted"""

  private val libTest: ModuleName = ModuleName("lib.test")

  private def addRunOfStackSpec(consolidation: Consolidation, nodes: String, events: String*): Unit =
    addRunOfStackSpecIn(consolidation, module, nodes, events*)

  private def addRunOfStackSpecIn(consolidation: Consolidation, runModule: ModuleName, nodes: String, events: String*): Unit =
    consolidation.addRun(runModule)(_.addAll(TestRunPart.Events(completedRunOf(eventLogOfStartedSuite("StackSpec", nodes, events*)))))

  private def whenTheConsolidationEnds(consolidation: Consolidation): ConsolidatedRoot = {
    When("the consolidation ends")
    consolidation.rootAfterEndingInto()
  }

  private def addRunOfStackSpecWherePopsEndedWith(consolidation: Consolidation, closingEvent: String, runModule: ModuleName = module): Unit =
    addRunOfStackSpecIn(consolidation, runModule, popsTest, """test "pops": TestStarting""", s"""test "pops": $closingEvent""", stackSpecCompleted)

  Feature("Failed nodes") {
    info("Each node of the consolidated output is the root, a module, a run, a suite, a scope or a test.")
    info("A node fails only where it has a failing outcome, has a failure attached, or has a failed child.")
    info("Whether a node failed is a yes-or-no fact about the node, separate from its outcome.")

    Rule("A node with a failing outcome fails") {
      info("A failing outcome is any outcome other than succeeded, ignored or pending.")

      Scenario("A canceled test has failed") {
        val consolidation = started()
        Given("test `pops` of suite `StackSpec` ended canceled")
        addRunOfStackSpecWherePopsEndedWith(consolidation, "TestCanceled")

        val root = whenTheConsolidationEnds(consolidation)

        Then("test `pops` should have failed")
        root.nodeNamed("pops").failed shouldBe true
      }

      Scenario("A pending test has not failed") {
        val consolidation = started()
        Given("test `pops` of suite `StackSpec` ended pending")
        addRunOfStackSpecWherePopsEndedWith(consolidation, "TestPending")

        val root = whenTheConsolidationEnds(consolidation)

        Then("test `pops` should not have failed")
        root.nodeNamed("pops").failed shouldBe false
      }
    }

    Rule("A node to which a failure is attached fails") {
      info("Failures are attached only to the root and to modules.")
      info("A module's compilation error is a failure attached to the module.")
      info("A message that carries an exception is not a failure attached to its node.")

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
        addRunOfStackSpec(consolidation, popsTest, (popsSucceeded :+ alertCarryingAnException :+ stackSpecCompleted)*)

        val root = whenTheConsolidationEnds(consolidation)

        Then("suite `StackSpec` should not have failed")
        root.nodeNamed("StackSpec").failed shouldBe false
      }
    }

    Rule("The module of a process that ends before any run exists in it has a failure attached") {
      Scenario("A module has a failure attached where one of its processes ends before any run exists in that process") {
        val consolidation = started()
        When("a process of `core.test` ends before any run exists in it")
        consolidation.addProcessEndedBeforeAnyRun(module)

        Then("`core.test` should have a failure attached saying that a process ended before any run existed in it")
        consolidation.root.coreTest.attachments.failures should contain("A process ended before any run existed in it")
      }
    }

    Rule("A node with a failed child fails") {
      Scenario("A failed test fails every node above it") {
        val consolidation = started()
        Given("test `pops` in scope `A Stack` of suite `StackSpec`, in run 1 of `core.test`, has failed")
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

        val whetherEachNodeFailed = Vector(
          "scope `A Stack`" -> root.nodeNamed("A Stack").failed,
          "suite `StackSpec`" -> root.nodeNamed("StackSpec").failed,
          "run 1" -> root.onlyRunOfCoreTest.failed,
          "`core.test`" -> root.coreTest.failed,
          "the root" -> root.failed
        )
        Then(s"each of these nodes should have failed:\n${DataTable.of("node")(whetherEachNodeFailed.map((node, _) => Vector(node))*)}")
        whetherEachNodeFailed.filterNot((_, failed) => failed).map((node, _) => node) shouldBe empty
      }
    }

    Rule("Failing because of a failed child gives a node no outcome") {
      Scenario("A completed suite whose test has failed has no outcome") {
        val consolidation = started()
        Given("test `pops` of suite `StackSpec` has failed")
        And("suite `StackSpec` completed")
        addRunOfStackSpecWherePopsEndedWith(consolidation, "TestFailed")

        val root = whenTheConsolidationEnds(consolidation)

        Then("suite `StackSpec` should have no outcome")
        root.nodeNamed("StackSpec").execution.outcome shouldBe None
      }
    }

    Rule("The test command fails where any node has failed") {
      info("The modules that failed the test command are the modules that have failed.")

      Scenario("Only the module that has failed fails the test command") {
        val consolidation = started()
        Given("Priya's test command ran the tests of `core.test` and `lib.test`")
        And("`core.test` has failed")
        addRunOfStackSpecWherePopsEndedWith(consolidation, "TestFailed")
        And("`lib.test` has not failed")
        addRunOfStackSpecWherePopsEndedWith(consolidation, "TestSucceeded", runModule = libTest)

        whenTheConsolidationEnds(consolidation)

        Then("the modules that failed the test command should be only `core.test`")
        consolidation.modulesFailingTheTestCommand shouldBe Vector(module)
      }

      Scenario("The test command does not fail where no node has failed") {
        val consolidation = started()
        Given("Priya's test command ran the tests of `core.test` alone")
        And("no node has failed")
        addRunOfStackSpecWherePopsEndedWith(consolidation, "TestSucceeded")

        whenTheConsolidationEnds(consolidation)

        Then("Priya's test command should not fail")
        consolidation.state.failed shouldBe false
      }
    }
  }
}
