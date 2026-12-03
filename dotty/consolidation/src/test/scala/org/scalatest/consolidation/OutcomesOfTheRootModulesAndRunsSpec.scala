package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutcomesOfTheRootModulesAndRunsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private def givenTheBuildHasCoreTest(): Consolidation = {
    Given("the build has the JVM test module `core.test`")
    started(moduleSelectors = Vector(ModuleSelector("core.test", Vector(module))))
  }

  private def whenTheTestCommandEnds(consolidation: Consolidation): ConsolidatedRoot = {
    When("the test command ends")
    consolidation.end()
    consolidation.root
  }

  extension (root: ConsolidatedRoot) {
    private def coreTest: ConsolidatedModule = root.modules.find(_.name == module).getOrElse(fail("expected the module core.test"))
  }

  Feature("Failures attached to the root") {

    Scenario("The root with a failure attached has the outcome aborted") {
      val consolidation = givenTheBuildHasCoreTest()
      Given("the root has a failure attached")
      consolidation.addRootFailure("evaluator lost")

      val root = whenTheTestCommandEnds(consolidation)

      Then("the root should have the outcome aborted")
      root.outcome shouldBe Some(NodeOutcome.Aborted)
    }

    Scenario("The root has no outcome when only a module has a failure attached") {
      val consolidation = givenTheBuildHasCoreTest()
      Given("`core.test` has a failure attached that shows the error of compiling it")
      consolidation.addModuleFailure(module, "core.test.compile failed")
      And("the root has no failure attached")

      val root = whenTheTestCommandEnds(consolidation)

      Then("the root should have no outcome")
      root.outcome shouldBe None
    }

    Scenario("The human-readable output shows the root with a failure attached as aborted") {
      val consolidation = givenTheBuildHasCoreTest()
      Given("the root has a failure attached")
      consolidation.addRootFailure("evaluator lost")

      When("the test command ends")
      val output = new HumanReadableLines
      consolidation.endInto(output.uncoloured)

      Then("the human-readable output should show the root as aborted")
      output.lines.map(_.trim) should contain("*** CONSOLIDATED TESTS ABORTED ***")
    }
  }

  Feature("The outcomes of modules and runs") {

    Scenario("A module with a failure attached has the outcome aborted") {
      val consolidation = givenTheBuildHasCoreTest()
      Given("`core.test` has a failure attached that says its tests did not run")
      consolidation.addModuleFailure(module, "the tests of core.test did not run")

      val root = whenTheTestCommandEnds(consolidation)

      Then("`core.test` should have the outcome aborted")
      root.coreTest.outcome shouldBe Some(NodeOutcome.Aborted)
    }

    Scenario("A module has no outcome when only the root has a failure attached") {
      val consolidation = givenTheBuildHasCoreTest()
      Given("the root has a failure attached")
      consolidation.addRootFailure("evaluator lost")
      And("`core.test` has no failure attached")
      // A module with nothing attached and no run appears under the root only once it has started or ended.
      consolidation.startModule(module)
      consolidation.endModule(module)

      val root = whenTheTestCommandEnds(consolidation)

      Then("`core.test` should have no outcome")
      root.coreTest.outcome shouldBe None
    }

    Scenario("A stopped run has the outcome stopped") {
      val consolidation = givenTheBuildHasCoreTest()
      Given("the run of `core.test` has stopped")
      consolidation.addRunOf(TestRunPart.Events("run started\nrun ended stopped"))

      val root = whenTheTestCommandEnds(consolidation)

      Then("the run of `core.test` should have the outcome stopped")
      root.coreTest.runs.map(_.outcome) shouldBe Vector(Some(NodeOutcome.Stopped))
    }

    Scenario("A completed run has no outcome") {
      val consolidation = givenTheBuildHasCoreTest()
      Given("the run of `core.test` has completed")
      consolidation.addRunOf(TestRunPart.Events("run started\nrun ended completed"))

      val root = whenTheTestCommandEnds(consolidation)

      Then("the run of `core.test` should have no outcome")
      root.coreTest.runs.map(_.outcome) shouldBe Vector(None)
    }
  }
}
