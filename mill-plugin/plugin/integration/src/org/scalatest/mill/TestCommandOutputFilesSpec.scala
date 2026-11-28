package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag

final class TestCommandOutputFilesSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with StackSuiteFixture {

  private val leftOver: String = "left over"

  private val testsTxt: os.SubPath = os.sub / "tests.txt"

  private val reports: os.SubPath = os.sub / "reports"

  private final case class WorkspaceEntry(name: String, whyItCannotExistHere: Option[String], create: (os.Path, os.SubPath) => Unit)

  private def fileHolding(name: String, text: String): WorkspaceEntry =
    WorkspaceEntry(name, None, (workspace, path) => new WorkspaceEntries(workspace).writeFile(path, text))

  private val fileAnEarlierTestCommandWrote: WorkspaceEntry = fileHolding("a file that an earlier test command wrote", leftOver)

  private val aFile: WorkspaceEntry = fileHolding("a file", "a file")

  private def andTheEntryExistsAt(build: FixtureBuild, entry: WorkspaceEntry, path: os.SubPath): Unit = {
    And(s"${entry.name} exists at $path")
    entry.create(build.workspace, path)
  }

  private def andTheWorkspaceHoldsNoFolderReports(build: FixtureBuild): Unit = {
    And("the build's workspace holds no folder reports")
    new WorkspaceEntries(build.workspace).removeAnythingAt(reports)
  }

  private def andPushesRecordsWhetherAFileExistsAtTestsTxt(build: FixtureBuild): Unit = {
    And("StackSuite's test pushes records, when it starts, whether a file exists at tests.txt")
    new StackSuiteSample(build).recordWhetherAFileExistsWhenPushesStarts(testsTxt)
  }

  private def andTheBuildAlsoHasMunitTest(build: FixtureBuild): Unit = {
    And("the build also has the JVM test module munit.test, which tests with MUnit")
    build.addMunitTestModule()
  }

  private def humanReadableLinesOnStdout(result: TestCommandResult): Seq[String] = result.treeLines ++ result.summaryLine

  Feature("Output files") {

    Scenario("The file holds the lines that stdout shows, without Mill's prefix", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val result = whenInvokedWith("-oHw", "-fHw", "tests.txt")(build.runTestCommandWithTicker)

        Then("the file tests.txt should hold the lines of the human-readable output on stdout, in the same order, each without Mill's prefix")
        withClue(result.debugString) {
          result.prefixedHumanReadableLines.filter(TestCommandResult.millPrefix.findPrefixOf(_).isDefined) should not be empty
          os.read.lines(build.workspace / testsTxt) shouldBe humanReadableLinesOnStdout(result)
        }
      }
    }

    Scenario("A relative path whose folder does not exist is written below the build's workspace root", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        andTheWorkspaceHoldsNoFolderReports(build)
        val result = whenInvokedWith("-fH", "reports/tests.txt")(build.runTestCommand)

        Then("the file reports/tests.txt below the build's workspace root should hold the human-readable output")
        shouldHoldTheHumanReadableOutput(build.workspace / reports / "tests.txt", result)
      }
    }

    Scenario("Under a bare -o, only the file holds the human-readable output", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val result = whenInvokedWith("-o", "-fH", "tests.txt")(build.runTestCommand)

        stdoutShouldHoldNoConsolidatedOutput(Then, result)
        theFileShouldHoldTheHumanReadableOutput(And, build, testsTxt, result)
      }
    }

    Scenario("Each of two -fH files receives the human-readable output", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val result = whenInvokedWith("-fH", "tests.txt", "-fH", "other.txt")(build.runTestCommand)

        theFileShouldHoldTheHumanReadableOutput(Then, build, testsTxt, result)
        And("the file other.txt should hold the same human-readable output as the file tests.txt")
        withClue(result.debugString) {
          os.read(build.workspace / "other.txt") shouldBe os.read(build.workspace / testsTxt)
        }
      }
    }

    Scenario("An -fH file receives the human-readable output beside an -fJ file's JSON output", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val result = whenInvokedWith("-fH", "tests.txt", "-fJ", "report.json")(build.runTestCommand)

        theFileShouldHoldTheHumanReadableOutput(Then, build, testsTxt, result)
        theFileShouldHoldJsonOutputHoldingCoreTest(And, build, os.sub / "report.json", result)
      }
    }

    Scenario("Each of two -fJ files receives the JSON output", AreaTag.Json) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val result = whenInvokedWith("-fJ", "report.json", "-fJ", "other.json")(build.runTestCommand)

        theFileShouldHoldJsonOutputHoldingCoreTest(Then, build, os.sub / "report.json", result)
        theFileShouldHoldJsonOutputHoldingCoreTest(And, build, os.sub / "other.json", result)
      }
    }

    Scenario("An -fH as the last argument fails the test command before any test starts", AreaTag.Arguments) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val result = whenInvokedWith("-fH")(build.runTestCommand)

        thenTheTestCommandShouldFail(result, "saying that -fH takes a path", "-fH takes a path")
        andNeitherTestShouldHaveRun(build)
        stdoutShouldHoldNoConsolidatedOutput(And, result)
      }
    }

    Scenario("A file an earlier test command wrote is gone before the first test starts", AreaTag.Json) {
      withStackSuiteBuild { build =>
        givenStackSuite()
        andTheEntryExistsAt(build, fileAnEarlierTestCommandWrote, testsTxt)
        andPushesRecordsWhetherAFileExistsAtTestsTxt(build)
        val result = whenInvokedWith("-fH", "tests.txt")(build.runTestCommand)

        Then("pushes should have recorded that no file existed at tests.txt")
        withClue(result.debugString) {
          build.markers should contain(StackSuiteSample.noFileExistedAt(testsTxt))
        }
      }
    }

    Scenario("A test module the test command cannot run leaves no file at the path", AreaTag.Json) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        andTheEntryExistsAt(build, fileAnEarlierTestCommandWrote, testsTxt)
        andTheBuildAlsoHasMunitTest(build)
        val result = whenInvokedWith("munit.test", "-fH", "tests.txt")(build.runTestCommand)

        Then("no file should exist at tests.txt")
        withClue(result.debugString) {
          os.exists(build.workspace / testsTxt) shouldBe false
        }
      }
    }

    val obstaclesAtTestsTxt = Seq(
      WorkspaceEntry("a folder", None, (workspace, path) => new WorkspaceEntries(workspace).makeFolder(path)),
      WorkspaceEntry(
        "a file that the test command has no permission to delete",
        Option.unless(scala.util.Properties.isWin)("a read-only file can be deleted from a writable folder outside Windows"),
        (workspace, path) => new FilesWithoutDeletePermission(workspace).write(path, leftOver)
      )
    )

    for (obstacle <- obstaclesAtTestsTxt) {
      Scenario(s"${obstacle.name.capitalize} at the -fH path fails the test command before any test starts", AreaTag.Json) {
        obstacle.whyItCannotExistHere.foreach(reason => cancel(reason))
        sharedStackSuiteBuild.use { build =>
          givenStackSuite()
          andTheEntryExistsAt(build, obstacle, testsTxt)
          val result = whenInvokedWith("-fH", "tests.txt")(build.runTestCommand)

          thenTheTestCommandShouldFail(result, "naming tests.txt", (build.workspace / testsTxt).toString)
          andNeitherTestShouldHaveRun(build)
          stdoutShouldHoldNoConsolidatedOutput(And, result)
        }
      }
    }

    Scenario("An -fH path inside a file fails the test command with the other outputs written", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        andTheEntryExistsAt(build, aFile, reports)
        val result = whenInvokedWith("-oH", "-fH", "reports/tests.txt", "-fJ", "report.json")(build.runTestCommand)

        thenTheTestCommandShouldFail(result, "naming reports/tests.txt", (build.workspace / reports / "tests.txt").toString)
        theFileShouldHoldJsonOutputHoldingCoreTest(And, build, os.sub / "report.json", result)
        stdoutShouldHoldTheHumanReadableOutput(And, result)
      }
    }

    val charactersOnAnFj = Seq("c", "w", "d")

    for (character <- charactersOnAnFj) {
      Scenario(s"An -fJ with the character $character writes the JSON output", AreaTag.Arguments) {
        sharedStackSuiteBuild.use { build =>
          givenStackSuite()
          val result = whenInvokedWith(s"-fJ$character", "report.json")(build.runTestCommand)

          theFileShouldHoldJsonOutputHoldingCoreTest(Then, build, os.sub / "report.json", result)
        }
      }
    }

    Scenario("-fJwd writes the JSON output that -fJ writes", AreaTag.Json) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val result = whenInvokedWith("-fJwd", "report.json", "-fJ", "other.json")(build.runTestCommand)

        Then("the file report.json should hold the same JSON output as the file other.json")
        withClue(result.debugString) {
          os.read(build.workspace / "report.json") shouldBe os.read(build.workspace / "other.json")
        }
      }
    }
  }
}
