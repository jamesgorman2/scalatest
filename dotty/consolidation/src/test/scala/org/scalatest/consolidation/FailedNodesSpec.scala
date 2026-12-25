package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class FailedNodesSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with ConsolidatedRuns {

  Feature("Failed nodes") {
    Rule("Failing because of a failed child gives a node no outcome") {
      Scenario("A completed suite whose test has failed has no outcome") {
        Given("test `pops` of suite `StackSpec` has failed")
        val popsFailed = Vector("""test "pops": TestStarting""", """test "pops": TestFailed""")
        And("suite `StackSpec` completed")
        val runOfStackSpec = completedRunOf(eventLogOfSuite("StackSpec", popsTest, popsFailed*))

        When("the consolidation ends")
        val state = stateAfterRunOf(runOfStackSpec)

        Then("suite `StackSpec` should have no outcome")
        state.nodeNamed("StackSpec").outcome shouldBe None
      }
    }
  }
}
