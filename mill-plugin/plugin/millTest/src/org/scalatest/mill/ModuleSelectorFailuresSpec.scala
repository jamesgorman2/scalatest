package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class ModuleSelectorFailuresSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ScalatestCommandInvocationSteps {

  Feature("scalatest/test fails before any test starts unless given module selectors that each resolve to JVM test modules") {

    Scenario("scalatest/test given nosuch.test, one resolving to no module, fails before any test starts") {
      ScalatestCommandWorld.within { world =>
        Given("the JVM module core, which is not a test module, and its JVM test module core.test, holding AddSuite")
        world.build.addTestModule("core.test", ScenarioTestModule(suites = Seq(SampleSuite("AddSuite", Seq(SampleTest("adds"))))))
        When("scalatest/test is given nosuch.test and -fJ report.json")
        val run = world.build.scalatestTest("nosuch.test", "-fJ", "report.json")

        Then("scalatest/test fails before any test starts")
        run.result.isLeft shouldBe true
        world.build.testsRun shouldBe empty

        And("the console holds scalatest/test's rejection: failed to resolve nosuch.test: ")
        failureMessageOf(run) should include("failed to resolve nosuch.test: ")

        And("the console holds no line of human-readable output")
        run.stdout shouldBe empty

        And("nothing exists at report.json")
        world.files.exists("report.json") shouldBe false
      }
    }
  }
}
