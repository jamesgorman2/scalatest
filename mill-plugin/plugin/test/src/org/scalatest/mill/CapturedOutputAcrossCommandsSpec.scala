package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class CapturedOutputAcrossCommandsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val coreTest: ModuleName = ModuleName("core.test")

  private val failingCalculatorSuite: SampleSuite =
    SampleSuite("CalculatorSuite", Seq(SampleTest("adds two numbers", failureMessage = Some("2 did not equal 3"), stdoutLines = Seq("dividing now"))))

  Feature("A run reaches the console only through the human-readable output") {

    Scenario("After a failing test is fixed, a second evaluation of scalatest/test shows the fixed run alone and succeeds") {
      val modules = new SampleJvmModules
      Given("CalculatorSuite, whose test adds two numbers has been changed to fail, and scalatest/test has run core.test")
      modules.add(coreTest, Seq(failingCalculatorSuite))
      modules.testCommand.execute(coreTest.value)
      When("the test is changed back to succeed, and scalatest/test runs core.test again")
      modules.add(coreTest, Seq(SampleSuite.calculatorSuite))
      val result = modules.testCommand.execute(coreTest.value)

      Then("the second human-readable output is Run 1:, holding the suite and the test's line, alone")
      HumanReadableLines.withoutColourOrIndent(modules.testCommand.stdoutWithoutSummaryLine) shouldBe
        Seq("[core.test]", "Run 1:", "CalculatorSuite:", "- adds two numbers", "[stdout] dividing now")

      And("the second evaluation of scalatest/test succeeds")
      result shouldBe Right(())
    }
  }
}
