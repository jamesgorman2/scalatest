package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.StubTestCommandBuild.jvmModule

final class CapturedOutputAcrossCommandsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val coreTest: ModuleName = ModuleName("core.test")

  private val failingCalculatorSuite: SampleSuite =
    SampleSuite("CalculatorSuite", Seq(SampleTest("adds two numbers", failureMessage = Some("2 did not equal 3"), stdoutLines = Seq("dividing now"))))

  Feature("A run's line holds what its worker wrote to stdout and stderr") {

    Scenario("After a failing test is fixed, a second test command shows the fixed run alone and succeeds") {
      val moduleFolders = new InMemoryModuleFolders
      Given("CalculatorSuite, whose test adds two numbers has been changed to fail, and the test command has run core.test")
      moduleFolders.write(coreTest, JvmTestModuleRun.eventLogFileName, SampleSuite.eventLog(Seq(failingCalculatorSuite)).mkString("\n"))
      When("the test is changed back to succeed, and the test command runs core.test again")
      val build = new StubTestCommandBuild(Seq(jvmModule(coreTest.value)), suites = Map(coreTest -> Seq(SampleSuite.calculatorSuite)))
      val second = new TestCommandUnderTest(moduleFolders.readByEachRun(build), clearedModuleFolder = moduleFolders.cleared)
      val result = second.execute(coreTest.value)

      Then("the second human-readable output is Run 1:, holding the suite and the test's line, alone")
      HumanReadableLines.withoutColourOrIndent(second.stdoutWithoutSummaryLine) shouldBe Seq("[core.test]", "Run 1:", "CalculatorSuite:", "- adds two numbers", "[stdout] dividing now")

      And("the second test command succeeds")
      result shouldBe Right(())
    }
  }
}
