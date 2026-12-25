package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class FailuresAttachedToTheRootSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with ScalatestTestSteps {

  Feature("Failures attached to the root") {
    Rule("The human-readable output shows the root as aborted when a failure is attached to it") {
      Scenario("The human-readable output shows the root with a failure attached as aborted") {
        val consolidation = givenTheBuildHasCoreTest()
        andTheRootHasAFailureAttached(consolidation)

        val output = new HumanReadableLines
        whenScalatestTestEnds(consolidation, output.uncoloured)

        Then("the human-readable output should show the root as aborted")
        output.lines.map(_.trim) should contain("*** CONSOLIDATED TESTS ABORTED ***")
      }
    }
  }
}
