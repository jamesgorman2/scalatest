package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutcomesOfModulesAndRunsSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with TestCommandSteps {

  Feature("The outcomes of modules and runs") {
    Rule("A module has the outcome aborted when a failure is attached to it, and no outcome otherwise") {
      Scenario("A module with a failure attached has the outcome aborted") {
        val consolidation = givenTheBuildHasCoreTest()
        And("`core.test` has a failure attached that says its tests did not run")
        consolidation.addModuleFailure(module, "the tests of core.test did not run")

        val root = whenTheTestCommandEnds(consolidation)

        Then("`core.test` should have the outcome aborted")
        root.coreTest.outcome shouldBe Some(NodeOutcome.Aborted)
      }

      Scenario("A module has no outcome when only the root has a failure attached") {
        val consolidation = givenTheBuildHasCoreTest()
        andTheRootHasAFailureAttached(consolidation)
        And("`core.test` has no failure attached")
        consolidation.addModuleWithNothingAttached(module)

        val root = whenTheTestCommandEnds(consolidation)

        Then("`core.test` should have no outcome")
        root.coreTest.outcome shouldBe None
      }
    }

    Rule("A run has an outcome only when it is aborted or stopped") {
      // A run that reported that it completed can still be aborted with reason process failed.

      Scenario("A stopped run has the outcome stopped") {
        val consolidation = givenTheBuildHasCoreTest()
        And("the run of `core.test` has stopped")
        consolidation.addRunOf(TestRunPart.Events("run started\nrun ended stopped"))

        val root = whenTheTestCommandEnds(consolidation)

        Then("the run of `core.test` should have the outcome stopped")
        root.coreTest.runs.map(_.outcome) shouldBe Vector(Some(NodeOutcome.Stopped))
      }

      Scenario("A completed run has no outcome") {
        val consolidation = givenTheBuildHasCoreTest()
        And("the run of `core.test` has completed")
        consolidation.addRunOf(TestRunPart.Events("run started\nrun ended completed"))

        val root = whenTheTestCommandEnds(consolidation)

        Then("the run of `core.test` should have no outcome")
        root.coreTest.runs.map(_.outcome) shouldBe Vector(None)
      }
    }
  }
}
