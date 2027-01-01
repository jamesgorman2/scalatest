package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class ModulesOwnScalaTestArgumentsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with BuildSteps {

  private val coreTest: String = "core.test"

  private val otherSuite: SampleSuite = SampleSuite("OtherSuite", Seq(SampleTest("other")))

  private def coreTestRunWithItsOwnArguments(world: ScalatestCommandWorld, moduleArguments: Seq[String], commandArguments: String*): CommandRun = {
    world.build.changeTestModule(coreTest)(_.copy(testArgsDefault = moduleArguments))
    world.build.scalatestTest(coreTest +: commandArguments*)
  }

  private def givenCalculatorSuiteAndOtherSuiteInAModuleWithItsOwnArguments(world: ScalatestCommandWorld, moduleArguments: String): Unit = {
    Given(s"CalculatorSuite and OtherSuite, in a module whose own ScalaTest arguments are $moduleArguments")
    world.build.addTestModule(coreTest, ScenarioTestModule(suites = Seq(calculatorSuite, otherSuite)))
  }

  private def theModulesTestWorkerReceivesNoScalaTestArguments(keyword: String => Unit, world: ScalatestCommandWorld): Unit = {
    keyword("the module's test worker receives no ScalaTest arguments")
    world.build.testArgumentsOfWorkers(coreTest) shouldBe Seq(Nil)
  }

  Feature("The module's own ScalaTest arguments") {

    Scenario("The module's own -oD leaves the human-readable output unchanged") {
      ScalatestCommandWorld.within { world =>
        givenCalculatorSuiteAndOtherSuiteInAModuleWithItsOwnArguments(world, "-oD")
        And("the module's testParallelism is false")
        When("scalatest/test runs core.test, and also runs it without the module's own arguments")
        val withoutArguments = coreTestRunWithItsOwnArguments(world, moduleArguments = Nil, "-oH")
        val run = coreTestRunWithItsOwnArguments(world, moduleArguments = Seq("-oD"), "-oH")

        Then("the human-readable output is the one scalatest/test writes with no module arguments")
        withoutArguments.stdoutWithoutColourOrIndent should contain allOf ("CalculatorSuite:", "OtherSuite:")
        run.stdout shouldBe withoutArguments.stdout

        And("no line on the console outside the human-readable output holds adds two numbers or Run completed in")
        run.stderr.linesIterator.filter(line => line.contains("adds two numbers") || line.contains("Run completed in")).toSeq shouldBe empty

        theModulesTestWorkerReceivesNoScalaTestArguments(And, world)
      }
    }

    Scenario("The module's own -s samples.OtherSuite selects the suite that runs") {
      ScalatestCommandWorld.within { world =>
        givenCalculatorSuiteAndOtherSuiteInAModuleWithItsOwnArguments(world, "-s samples.OtherSuite")
        When("scalatest/test runs core.test")
        val run = coreTestRunWithItsOwnArguments(world, moduleArguments = Seq("-s", "samples.OtherSuite"))

        Then("the human-readable output holds OtherSuite and not CalculatorSuite")
        run.stdoutWithoutColourOrIndent should contain("OtherSuite:")
        run.stdoutWithoutColourOrIndent should not contain "CalculatorSuite:"

        theModulesTestWorkerReceivesNoScalaTestArguments(And, world)
      }
    }
  }
}
