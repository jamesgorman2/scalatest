package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutputFilesSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with BuildSteps
    with TestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private def pushesRecordsWhetherAFileExistsAtTestsTxt(keyword: String => Unit, world: TestCommandWorld): FileExistenceAtTestStart = {
    keyword("StackSuite's test pushes records, when it starts, whether a file exists at tests.txt")
    FileExistenceAtTestStart.recordedByPushes(world, "tests.txt")
  }

  private def theBuildAlsoHasMunitTest(keyword: String => Unit, world: TestCommandWorld): Unit = {
    keyword("the build also has the JVM test module munit.test, which tests with MUnit")
    world.changeBuild(_.withModuleNotTestingWithScalaTest("munit.test"))
  }

  Feature("Output files") {

    Scenario("Under a bare -o, only the file holds the human-readable output") {
      val world = givenTheBackground()
      whenInvokedWith(world)("-o", "-fH", "tests.txt")

      stdoutShouldHoldNoConsolidatedOutput(Then, world)
      theFileShouldHoldTheHumanReadableOutput(And, world, "tests.txt")
    }

    Scenario("Each of two -fH files receives the human-readable output") {
      val world = givenTheBackground()
      whenInvokedWith(world)("-fH", "tests.txt", "-fH", "other.txt")

      theFileShouldHoldTheHumanReadableOutput(Then, world, "tests.txt")
      theFileShouldHoldTheSameHumanReadableOutputAs(And, world, "other.txt", "tests.txt")
    }

    Scenario("An -fH as the last argument fails the test command before any test starts") {
      val world = givenTheBackground()
      val result = whenInvokedWith(world)("-fH")

      theTestCommandShouldFail(Then, result, "saying that -fH takes a path", "-fH takes a path")
      neitherTestShouldHaveRun(And, world)
      stdoutShouldHoldNoConsolidatedOutput(And, world)
    }

    Scenario("A file an earlier test command wrote is gone before the first test starts") {
      val world = givenTheBackground()
      aFileAnEarlierTestCommandWroteExistsAt(And, world, "tests.txt")
      val existence = pushesRecordsWhetherAFileExistsAtTestsTxt(And, world)
      whenInvokedWith(world)("-fH", "tests.txt")

      Then("pushes should have recorded that no file existed at tests.txt")
      existence.eachStart should contain(false)
    }

    Scenario("A test module the test command cannot run leaves no file at the path") {
      val world = givenTheBackground()
      aFileAnEarlierTestCommandWroteExistsAt(And, world, "tests.txt")
      theBuildAlsoHasMunitTest(And, world)
      whenInvokedWith(world)("munit.test", "-fH", "tests.txt")

      Then("no file should exist at tests.txt")
      world.outputFiles.exists("tests.txt") shouldBe false
    }

    Scenario("An -fH path inside a file fails the test command with the other outputs written") {
      val world = givenTheBackground()
      aFileExistsAt(And, world, "reports")
      val result = whenInvokedWith(world)("-oH", "-fH", "reports/tests.txt", "-fJ", "report.json")

      theTestCommandShouldFail(Then, result, "naming reports/tests.txt", world.outputFiles.pathOf("reports/tests.txt").toString)
      theFileShouldHoldJsonOutputHoldingCoreTest(And, world, "report.json")
      stdoutShouldHoldTheHumanReadableOutput(And, world)
    }

    Scenario("A file that the test command has no permission to delete at the -fH path fails the test command before any test starts") {
      val world = givenTheBackground()
      andAFileWithoutDeletePermissionExistsAt(world, "tests.txt")
      val result = whenInvokedWith(world)("-fH", "tests.txt")

      theTestCommandShouldFail(Then, result, "naming tests.txt", world.outputFiles.pathOf("tests.txt").toString)
      neitherTestShouldHaveRun(And, world)
      stdoutShouldHoldNoConsolidatedOutput(And, world)
    }

    val charactersOnAnFj = Seq("c", "w", "d")

    for (character <- charactersOnAnFj) {
      Scenario(s"An -fJ with the character $character writes the JSON output") {
        val world = givenTheBackground()
        whenInvokedWith(world)(s"-fJ$character", "report.json")

        theFileShouldHoldJsonOutputHoldingCoreTest(Then, world, "report.json")
      }
    }

    Scenario("-fJwd writes the JSON output that -fJ writes") {
      val world = givenTheBackground()
      whenInvokedWith(world)("-fJwd", "report.json", "-fJ", "other.json")

      theFileShouldHoldTheSameJsonOutputAs(Then, world, "report.json", "other.json")
    }
  }
}
