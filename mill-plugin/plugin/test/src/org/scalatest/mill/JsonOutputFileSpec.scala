package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class JsonOutputFileSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with TestCommandInvocationSteps {

  private val report: String = "report.json"

  Feature("Deleting and writing the -fJ file") {

    Scenario("A folder at the path fails the test command before any test starts, naming the path, and is kept") {
      val world = TestCommandWorld.withSuites("core.test" -> Seq(SampleSuite.calculatorSuite))
      Given("CalculatorSuite, and a folder at <report> holding the file keep.txt")
      world.outputFiles.addFolderHolding(report, "keep.txt")
      When("the test command is invoked as mill scalatest/test core.test -fJ <report>")
      val result = world.testCommand.execute("core.test", "-fJ", world.outputFiles.pathOf(report).toString)

      Then("the test command fails before any test starts, and its failure names <report>")
      failureMessageOf(result) should include(world.outputFiles.pathOf(report).toString)
      world.build.testsRun.names shouldBe empty

      And("the console holds no line of human-readable output")
      world.testCommand.stdout shouldBe empty

      And("the folder at <report> still holds the file keep.txt")
      world.outputFiles.folderHolds(report, "keep.txt") shouldBe true
    }
  }
}
