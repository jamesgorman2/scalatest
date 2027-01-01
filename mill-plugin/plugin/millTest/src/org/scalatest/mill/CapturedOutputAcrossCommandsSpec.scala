package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class CapturedOutputAcrossCommandsSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with BuildSteps
    with ScalatestCommandInvocationSteps {

  private val failingCalculatorSuite: SampleSuite =
    calculatorSuite.copy(tests = calculatorSuite.tests.map(_.copy(failureMessage = Some("2 did not equal 3"))))

  Feature("A run reaches the console only through the human-readable output") {

    Scenario("After a failing test is fixed, a second evaluation of scalatest/test shows the fixed run alone and succeeds") {
      ScalatestCommandWorld.within { world =>
        Given("CalculatorSuite, whose test adds two numbers has been changed to fail, and scalatest/test has run core.test")
        world.build.addTestModule("core.test", ScenarioTestModule(suites = Seq(failingCalculatorSuite)))
        world.build.scalatestTest("core.test").result shouldBe Left("scalatest/test: The tests of core.test failed")
        When("the test is changed back to succeed, and scalatest/test runs core.test again")
        world.build.changeTestModule("core.test")(_.copy(suites = Seq(calculatorSuite)))
        val run = world.build.scalatestTest("core.test", "-oH")

        Then("the second human-readable output is Run 1:, holding the suite and the test's line, alone")
        run.stdoutWithoutColourOrIndent.dropRight(1) shouldBe
          Seq("[core.test]", "Run 1:", "CalculatorSuite:", "- adds two numbers", "[stdout] dividing now")

        And("the second evaluation of scalatest/test succeeds")
        run.result shouldBe Right(())
      }
    }
  }
}
