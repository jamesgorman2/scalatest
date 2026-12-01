package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import scala.collection.mutable

final class ModulesOwnScalaTestArgumentsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val suites: Seq[SampleSuite] = Seq(SampleSuite.calculatorSuite, SampleSuite("OtherSuite", Seq(SampleTest("other"))))

  private final case class ModuleRun(humanReadableOutput: Seq[String], console: Seq[String])

  /**
   * Runs the module's suites as ScalaTest runs them in a Mill test worker given the run's arguments: only the suites
   * that `-s` arguments name, or every suite where none is given. For each `-o` argument, ScalaTest's standard-output
   * reporter writes each test's line and the run's `Run completed in` line through Mill's test logger to Mill's console.
   */
  private def runWithModuleArguments(moduleArguments: Seq[String]): ModuleRun = {
    val kept = ModuleScalaTestArguments.kept(moduleArguments).getOrElse(fail(s"ScalaTest does not recognise $moduleArguments"))
    val runnerArguments = RunArguments.from(kept, Nil).commandLine
    val named = runnerArguments.sliding(2).collect { case Seq("-s", suiteClass) => suiteClass }.toSeq
    val suitesRun = if (named.isEmpty) suites else suites.filter(suite => named.contains(suite.className.value))
    val console = mutable.Buffer.empty[String]
    if (runnerArguments.exists(_.startsWith("-o"))) {
      console ++= suitesRun.flatMap(_.tests).map(test => s"- ${test.name}")
      console += "Run completed in 12 milliseconds."
    }
    val consolidationUnderTest = new ConsolidationUnderTest
    SampleSuite.addRun(consolidationUnderTest.consolidation, ModuleName("core.test"), suitesRun)
    consolidationUnderTest.consolidation.end()
    ModuleRun(consolidationUnderTest.output, console.toSeq)
  }

  Feature("The module's own ScalaTest arguments") {

    for (moduleArguments <- Seq(Seq("-oD"), Seq("-s", "samples.OtherSuite"))) {
      Scenario(s"The module's own ${moduleArguments.mkString(" ")} leaves the human-readable output unchanged") {
        Given(s"CalculatorSuite and OtherSuite, in a module whose own ScalaTest arguments are ${moduleArguments.mkString(" ")}")
        And("the module's testParallelism is false")
        When("the test command runs core.test, and also runs it without the module's own arguments")
        val withoutArguments = runWithModuleArguments(Nil)
        val run = runWithModuleArguments(moduleArguments)

        Then("the human-readable output is the one the test command writes with no module arguments")
        withoutArguments.humanReadableOutput.map(_.trim) should contain allOf ("CalculatorSuite:", "OtherSuite:")
        run.humanReadableOutput shouldBe withoutArguments.humanReadableOutput

        And("no line on the console outside the human-readable output holds adds two numbers or Run completed in")
        run.console.filter(line => line.contains("adds two numbers") || line.contains("Run completed in")) shouldBe empty
      }
    }
  }
}
