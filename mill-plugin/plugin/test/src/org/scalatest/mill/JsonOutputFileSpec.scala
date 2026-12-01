package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class JsonOutputFileSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val report: String = "report.json"

  private def probeSuiteFindingNoReport(outputFiles: WorkspaceOutputFiles): SampleSuite =
    SampleSuite("ProbeSuite", Seq(SampleTest.running("finds no report")(Option.when(outputFiles.exists(report))(s"something exists at $report"))))

  private def withCalculatorSuite(): TestCommandWorld = TestCommandWorld.withSuites("core.test" -> Seq(SampleSuite.calculatorSuite))

  private def whenInvokedWritingJsonOutputTo(world: TestCommandWorld, description: String, file: String): Either[TestCommandFailure, Unit] = {
    When(s"the test command is invoked as mill scalatest/test core.test -fJ $description")
    world.testCommand.execute("core.test", "-fJ", world.outputFiles.pathOf(file).toString)
  }

  private def messageOf(result: Either[TestCommandFailure, Unit]): String = result.swap.getOrElse(fail("the test command succeeded")).message

  Feature("The -fJ argument") {

    Scenario("No file is at the path while the run executes") {
      Given("ProbeSuite, whose test finds no report succeeds only where nothing exists at the path its config map gives under report")
      val emptyWorld = TestCommandWorld.withSuites("core.test" -> Nil)
      val world = emptyWorld.withBuild(_.withSuites(ModuleName("core.test"), Seq(probeSuiteFindingNoReport(emptyWorld.outputFiles))))
      And("the file at <report> holds the text left over, and the module's testArgsDefault is -Dreport=<report>")
      world.outputFiles.addFile(report)
      whenInvokedWritingJsonOutputTo(world, "<report>", report)

      Then("the JSON output holds the test finds no report, succeeded")
      world.outputFiles.jsonRoot(report).testOutcome("finds no report") shouldBe Some("succeeded")
    }
  }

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

    Scenario("A path inside a regular file fails the test command after the runs end, naming the path, and the human-readable output is still written") {
      Given("CalculatorSuite, and a regular file at <blocker>")
      val world = withCalculatorSuite()
      world.outputFiles.addRegularFile("blocker")
      val result = whenInvokedWritingJsonOutputTo(world, "<blocker>/report.json", s"blocker/$report")

      Then("the console holds the human-readable output, whose lines include - adds two numbers")
      world.testCommand.stdoutWithoutColourOrIndent should contain("- adds two numbers")

      And("the test command fails, and its failure names <blocker>/report.json")
      messageOf(result) should include(world.outputFiles.pathOf(s"blocker/$report").toString)
    }
  }
}
