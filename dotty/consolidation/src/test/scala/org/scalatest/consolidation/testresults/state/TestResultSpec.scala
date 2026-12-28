package org.scalatest.consolidation.testresults.state

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class TestResultSpec extends AnyWordSpec with should.Matchers with StateBuilders {

  private val stackStructure: String =
    """|structure
       |  suite "StackSpec", class "samples.StackSpec"
       |    scope "A Stack", label "A Stack"
       |      test "pops", label "- pops", ignored"""

  private def stateOfEndedRun(testEvents: String*): ConsolidatedTestResultState = {
    val consolidation = started()
    val suiteEvents = ("""suite "StackSpec": SuiteStarting""" +: testEvents) :+ """suite "StackSpec": SuiteCompleted"""
    runOfCoreGiven(consolidation, (stackStructure +: suiteEvents :+ runCompletes)*).end()
    consolidation.state
  }

  private def hasTestResultAboveTest(state: ConsolidatedTestResultState): Vector[Boolean] =
    Vector(state.nodeNamed("A Stack").hasTestResult, state.nodeNamed("StackSpec").hasTestResult, state.onlyRunOfCoreTest.hasTestResult)

  "A test its structure marks ignored" when {
    "no event reported it" should {
      "not be a test result" in {
        stateOfEndedRun().nodeNamed("pops").hasTestResult shouldBe false
      }
      "not give its scope, suite or run a test result" in {
        hasTestResultAboveTest(stateOfEndedRun()) shouldBe Vector.fill(3)(false)
      }
    }

    "a TestIgnored event reported it" should {
      "be a test result" in {
        stateOfEndedRun("""test "pops": TestIgnored""").nodeNamed("pops").hasTestResult shouldBe true
      }
      "give its scope, suite and run a test result" in {
        hasTestResultAboveTest(stateOfEndedRun("""test "pops": TestIgnored""")) shouldBe Vector.fill(3)(true)
      }
    }
  }
}
