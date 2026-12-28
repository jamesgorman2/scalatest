package org.scalatest.consolidation.testresults.state

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ExecutionNodeFailedSpec extends AnyWordSpec with should.Matchers with StateBuilders {

  private val stackStructure: String =
    """|structure
       |  suite "StackSpec", class "samples.StackSpec"
       |    scope "A Stack", label "A Stack"
       |      test "pops", label "- pops""""

  private val stackStructureWithoutScope: String =
    """|structure
       |  suite "StackSpec", class "samples.StackSpec"
       |    test "pops", label "- pops""""

  private def stateAfterCompletedStackSpecRunOf(structure: String, events: String*): ConsolidatedTestResultState = {
    val consolidation = started()
    val suiteEvents = ("""suite "StackSpec": SuiteStarting""" +: events) :+ """suite "StackSpec": SuiteCompleted"""
    runOfCoreGiven(consolidation, (structure +: suiteEvents :+ runCompletes)*).end()
    consolidation.state
  }

  private def popsFailedWhereItSent(popsEvents: String*): Boolean =
    stateAfterCompletedStackSpecRunOf(stackStructureWithoutScope, popsEvents.map(event => s"""test "pops": $event""")*).nodeNamed("pops").failed

  "A test" should {
    "not have failed where it succeeded" in {
      popsFailedWhereItSent("TestStarting", "TestSucceeded") shouldBe false
    }
    "not have failed where an event reported it ignored" in {
      popsFailedWhereItSent("TestIgnored") shouldBe false
    }
    "not have failed where it is pending" in {
      popsFailedWhereItSent("TestStarting", "TestPending") shouldBe false
    }
    "have failed where it failed" in {
      popsFailedWhereItSent("TestStarting", "TestFailed") shouldBe true
    }
    "have failed where it was canceled" in {
      popsFailedWhereItSent("TestStarting", "TestCanceled") shouldBe true
    }
    "have failed where it was aborted" in {
      popsFailedWhereItSent("TestStarting") shouldBe true
    }
    "have failed where it did not run" in {
      popsFailedWhereItSent() shouldBe true
    }
    "have failed where it succeeded after running a suite whose test failed" in {
      val consolidation = started()
      runOfCoreGiven(
        consolidation,
        """|structure
           |  suite "OuterSpec", class "samples.OuterSpec"
           |    test "runs the helper", label "- runs the helper"
           |suite "OuterSpec": SuiteStarting
           |test "runs the helper": TestStarting
           |structure under test "runs the helper"
           |  suite "HelperSpec", class "samples.HelperSpec"
           |    test "helps", label "- helps"
           |suite "HelperSpec": SuiteStarting
           |test "helps": TestStarting
           |test "helps": TestFailed
           |suite "HelperSpec": SuiteCompleted
           |test "runs the helper": TestSucceeded
           |suite "OuterSpec": SuiteCompleted""",
        runCompletes
      ).end()
      consolidation.state.nodeNamed("runs the helper").failed shouldBe true
    }
  }

  "A scope with no outcome whose tests all succeeded" should {
    "not have failed" in {
      val state = stateAfterCompletedStackSpecRunOf(
        stackStructure,
        """scope "A Stack": ScopeOpened""",
        """test "pops": TestStarting""",
        """test "pops": TestSucceeded""",
        """scope "A Stack": ScopeClosed"""
      )
      state.nodeNamed("A Stack").failed shouldBe false
    }
  }

  "A suite whose tests all succeeded" should {
    "not have failed where it sent an alert carrying an exception" in {
      val state = stateAfterCompletedStackSpecRunOf(
        stackStructureWithoutScope,
        """test "pops": TestStarting""",
        """test "pops": TestSucceeded""",
        """suite "StackSpec": AlertProvided(message: "slow", throwable: java.lang.IllegalStateException "late")"""
      )
      state.nodeNamed("StackSpec").failed shouldBe false
    }
  }

  "A failed test" should {
    "fail its scope, suite, run, module and the consolidation" in {
      val consolidation = started()
      runOfCoreGiven(
        consolidation,
        stackStructure,
        """|suite "StackSpec": SuiteStarting
           |scope "A Stack": ScopeOpened
           |test "pops": TestStarting
           |test "pops": TestFailed
           |scope "A Stack": ScopeClosed
           |suite "StackSpec": SuiteCompleted""",
        runCompletes
      ).end()
      consolidation.module(core).end()
      consolidation.end()
      val state = consolidation.state
      Vector(state.nodeNamed("A Stack").failed, state.nodeNamed("StackSpec").failed, state.onlyRunOfCoreTest.failed, state.coreTest.failed, state.failed) shouldBe
        Vector.fill(5)(true)
    }
  }
}
