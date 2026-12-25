package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class JsonOutputTimesSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with BuildSteps
    with ScalatestCommandInvocationSteps {

  Feature("The root, the module and the run in the JSON output") {

    Scenario("The root's times enclose the module's, and the module's enclose the run's") {
      ScalatestCommandWorld.within { world =>
        givenCoreTestHoldsCalculatorSuite(world)
        whenInvokedWith(world)("-fJ", "report.json")
        val root = world.files.jsonRoot("report.json")
        val module = root.moduleNode(ModuleName("core.test"))
        val run = module.runs.head

        Then("the root's startedAt is no later than the module's, and the module's is no later than the run's")
        root.startedAt should be <= module.startedAt
        module.startedAt should be <= run.startedAt

        And("the run's endedAt is no later than the module's, and the module's is no later than the root's")
        run.endedAt should be <= module.endedAt
        module.endedAt should be <= root.endedAt

        And("the root's duration is its endedAt less its startedAt, and so is the module's")
        root.duration shouldBe root.endedAt - root.startedAt
        module.duration shouldBe module.endedAt - module.startedAt
      }
    }
  }
}
