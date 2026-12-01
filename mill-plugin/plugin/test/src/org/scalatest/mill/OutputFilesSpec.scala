package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.StubTestCommandBuild.jvmModule
import scala.collection.mutable

final class OutputFilesSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with BuildSteps
    with TestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private val noFileExistedAtTestsTxt: String = "no file existed at tests.txt"

  private def aFileAnEarlierTestCommandWroteExistsAt(keyword: String => Unit, world: TestCommandWorld, file: String): Unit = {
    keyword(s"a file that an earlier test command wrote exists at $file")
    world.outputFiles.addFile(file)
  }

  private def aFileExistsAt(keyword: String => Unit, world: TestCommandWorld, file: String): Unit = {
    keyword(s"a file exists at $file")
    world.outputFiles.addRegularFile(file)
  }

  private def aFolderExistsAt(keyword: String => Unit, world: TestCommandWorld, folder: String): Unit = {
    keyword(s"a folder exists at $folder")
    world.outputFiles.addFolderHolding(folder)
  }

  private def pushesRecordsWhetherAFileExistsAtTestsTxt(keyword: String => Unit, world: TestCommandWorld): (TestCommandWorld, mutable.Buffer[String]) = {
    keyword("StackSuite's test pushes records, when it starts, whether a file exists at tests.txt")
    val recorded = mutable.Buffer.empty[String]
    val recordingPushes = SampleTest.running("pushes") {
      recorded += (if (world.outputFiles.exists("tests.txt")) "a file existed at tests.txt" else noFileExistedAtTestsTxt)
      None
    }
    val stackSuite = SampleSuite.stackSuite.copy(tests = SampleSuite.stackSuite.tests.map(test => if (test.name == "pushes") recordingPushes else test))
    (world.withBuild(_.withSuites(ModuleName("core.test"), Seq(stackSuite))), recorded)
  }

  private def theBuildAlsoHasMunitTest(keyword: String => Unit, world: TestCommandWorld): TestCommandWorld = {
    keyword("the build also has the JVM test module munit.test, which tests with MUnit")
    world.withBuild(_.withModule(jvmModule("munit.test"), ModuleCheck(Nil, Set.empty)))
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
      val background = givenTheBackground()
      aFileAnEarlierTestCommandWroteExistsAt(And, background, "tests.txt")
      val (world, recorded) = pushesRecordsWhetherAFileExistsAtTestsTxt(And, background)
      whenInvokedWith(world)("-fH", "tests.txt")

      Then(s"pushes should have recorded that $noFileExistedAtTestsTxt")
      recorded should contain(noFileExistedAtTestsTxt)
    }

    Scenario("A test module the test command cannot run leaves no file at the path") {
      val background = givenTheBackground()
      aFileAnEarlierTestCommandWroteExistsAt(And, background, "tests.txt")
      val world = theBuildAlsoHasMunitTest(And, background)
      whenInvokedWith(world)("munit.test", "-fH", "tests.txt")

      Then("no file should exist at tests.txt")
      world.outputFiles.exists("tests.txt") shouldBe false
    }

    Scenario("A folder at the -fH path fails the test command before any test starts") {
      val world = givenTheBackground()
      aFolderExistsAt(And, world, "tests.txt")
      val result = whenInvokedWith(world)("-fH", "tests.txt")

      theTestCommandShouldFail(Then, result, "naming tests.txt", world.outputFiles.pathOf("tests.txt").toString)
      neitherTestShouldHaveRun(And, world)
      stdoutShouldHoldNoConsolidatedOutput(And, world)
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
