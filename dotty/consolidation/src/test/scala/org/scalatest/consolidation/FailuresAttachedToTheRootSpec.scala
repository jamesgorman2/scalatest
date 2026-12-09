package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class FailuresAttachedToTheRootSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with TestCommandSteps {

  Feature("Failures attached to the root") {
    info("The root is the node of the consolidated output that stands for an evaluation of scalatest/test as a whole. The root contains the modules that the evaluation selected.")
    info("A root failure is an exception that scalatest/test captures while the consolidation is open and that cannot be attributed to a module, a run or a test. An example is the exception that Mill's evaluation of the selected modules' tests throws.")
    info("It is also a root failure when Mill's evaluation of the selected modules' tests returns while a module's tests are still running.")

    Rule("The root has the outcome aborted when a failure is attached to it, and no outcome otherwise") {
      Scenario("The root with a failure attached has the outcome aborted") {
        val consolidation = givenTheBuildHasCoreTest()
        andTheRootHasAFailureAttached(consolidation)

        val root = whenTheTestCommandEnds(consolidation)

        Then("the root should have the outcome aborted")
        root.outcome shouldBe Some(NodeOutcome.Aborted)
      }

      Scenario("The root has no outcome when only a module has a failure attached") {
        val consolidation = givenTheBuildHasCoreTest()
        And("`core.test` has a failure attached that shows the error of compiling it")
        consolidation.addModuleFailure(module, "core.test.compile failed")
        And("the root has no failure attached")
        // Nothing in this scenario attaches a failure to the root.

        val root = whenTheTestCommandEnds(consolidation)

        Then("the root should have no outcome")
        root.outcome shouldBe None
      }
    }

    Rule("The human-readable output shows the root as aborted when a failure is attached to it") {
      Scenario("The human-readable output shows the root with a failure attached as aborted") {
        val consolidation = givenTheBuildHasCoreTest()
        andTheRootHasAFailureAttached(consolidation)

        val output = new HumanReadableLines
        whenTheTestCommandEnds(consolidation, output.uncoloured)

        Then("the human-readable output should show the root as aborted")
        output.lines.map(_.trim) should contain("*** CONSOLIDATED TESTS ABORTED ***")
      }
    }
  }
}
