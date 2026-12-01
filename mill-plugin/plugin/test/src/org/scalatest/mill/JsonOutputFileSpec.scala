package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class JsonOutputFileSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val report: String = "report.json"

  private def withCalculatorSuite(): TestCommandWorld = TestCommandWorld.withSuites("core.test" -> Seq(SampleSuite.calculatorSuite))

  private def whenInvokedWritingJsonOutputTo(world: TestCommandWorld, description: String, file: String): Either[TestCommandFailure, Unit] = {
    When(s"the test command is invoked as mill scalatest/test core.test -fJ $description")
    world.testCommand.execute("core.test", "-fJ", world.outputFiles.pathOf(file).toString)
  }

  private def messageOf(result: Either[TestCommandFailure, Unit]): String = result.swap.getOrElse(fail("the test command succeeded")).message

  Feature("Deleting and writing the -fJ file") {

    Scenario("A folder at the path fails the test command before any test starts, naming the path, and is kept") {
      Given("CalculatorSuite, and a folder at <report> holding the file keep.txt")
      val world = withCalculatorSuite()
      world.outputFiles.addFolderHolding(report, "keep.txt")
      val result = whenInvokedWritingJsonOutputTo(world, "<report>", report)

      Then("the test command fails before any test starts, and its failure names <report>")
      messageOf(result) should include(world.outputFiles.pathOf(report).toString)
      world.build.testsRun shouldBe empty

      And("the console holds no line of human-readable output")
      world.testCommand.stdout shouldBe empty

      And("the folder at <report> still holds the file keep.txt")
      world.outputFiles.folderHolds(report, "keep.txt") shouldBe true
    }
  }
}
