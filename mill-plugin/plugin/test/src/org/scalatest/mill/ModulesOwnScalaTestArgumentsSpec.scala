package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class ModulesOwnScalaTestArgumentsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val coreTest: ModuleName = ModuleName("core.test")

  private val suites: Seq[SampleSuite] = Seq(SampleSuite.calculatorSuite, SampleSuite("OtherSuite", Seq(SampleTest("other"))))

  private def coreTestRunWithItsOwnArguments(moduleArguments: Seq[String]): SampleJvmModules = {
    val modules = new SampleJvmModules
    modules.add(coreTest, suites, moduleArguments)
    modules.testCommand.execute(coreTest.value)
    modules
  }

  Feature("The module's own ScalaTest arguments") {

    for (moduleArguments <- Seq(Seq("-oD"), Seq("-s", "samples.OtherSuite"))) {
      Scenario(s"The module's own ${moduleArguments.mkString(" ")} leaves the human-readable output unchanged") {
        Given(s"CalculatorSuite and OtherSuite, in a module whose own ScalaTest arguments are ${moduleArguments.mkString(" ")}")
        And("the module's testParallelism is false")
        When("the test command runs core.test, and also runs it without the module's own arguments")
        val withoutArguments = coreTestRunWithItsOwnArguments(Nil)
        val run = coreTestRunWithItsOwnArguments(moduleArguments)

        Then("the human-readable output is the one the test command writes with no module arguments")
        withoutArguments.testCommand.stdoutWithoutColourOrIndent should contain allOf ("CalculatorSuite:", "OtherSuite:")
        run.testCommand.stdout shouldBe withoutArguments.testCommand.stdout

        And("no line on the console outside the human-readable output holds adds two numbers or Run completed in")
        run.console.filter(line => line.contains("adds two numbers") || line.contains("Run completed in")) shouldBe empty
      }
    }
  }
}
