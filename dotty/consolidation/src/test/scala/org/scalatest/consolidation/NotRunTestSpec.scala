package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class NotRunTestSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs with EmittedRuns {

  Feature("A registered test for which the run sends no event, and which is neither attributed nor marked ignored, fails the test command") {

    Scenario("A test ConfigMapWrapperSuite registers only under an empty config map is shown as not run, and fails the test command") {
      Given("ConfigSpec, run through ConfigMapWrapperSuite, whose scope \"A config\" holds \"remote\" where its config map holds db, and \"local\" where it does not")
      And("the module's own ScalaTest arguments are -Ddb=on")
      When("mill scalatest/test core.test is invoked")
      val eventLog = eventLogOfFrameworkRun(Seq(classOf[samples.ConfigSpec]), Seq("-Ddb=on"))
      val consolidation = started()
      val output = new HumanReadableLines
      endAfter(consolidation, Vector(output.uncoloured))(_.addRunOf(eventLog))

      Then("the human-readable output shows \"remote\", then \"local\" as not run")
      output.colourMarkedOutput should showLines(
        """
        A config
          - remote
          - local *** NOT RUN ***
        """
      )

      And("the test command fails")
      consolidation.modulesFailingTheTestCommand shouldBe Vector(module)
    }
  }
}
