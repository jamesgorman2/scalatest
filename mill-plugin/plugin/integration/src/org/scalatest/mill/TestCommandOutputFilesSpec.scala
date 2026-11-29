package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.HumanReadableOutputFile.testsTxt
import org.scalatest.mill.HumanReadableOutputPlace.InFile
import org.scalatest.mill.HumanReadableOutputPlace.InTestsTxt
import org.scalatest.mill.HumanReadableOutputPlace.OnStdout
import org.scalatest.mill.tags.AreaTag

final class TestCommandOutputFilesSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with StackSuiteFixture {

  private val leftOver: String = "left over"

  private val reports: os.SubPath = os.sub / "reports"

  private final case class EntryToCreate(description: String, whyItCannotExistHere: Option[String], create: (FixtureBuild, os.SubPath) => Unit)

  private def fileHolding(text: String, description: String): EntryToCreate =
    EntryToCreate(description, None, (build, path) => build.workspaceEntries.writeFile(path, text))

  private val fileAnEarlierTestCommandWrote: EntryToCreate = fileHolding(leftOver, description = "a file that an earlier test command wrote")

  private val aFile: EntryToCreate = fileHolding("a file", description = "a file")

  private def theEntryExistsAt(keyword: String => Unit, build: FixtureBuild, entry: EntryToCreate, path: os.SubPath): Unit = {
    keyword(s"${entry.description} exists at $path")
    entry.create(build, path)
  }

  private def theWorkspaceHoldsNoFolderReports(keyword: String => Unit, build: FixtureBuild): Unit = {
    keyword("the build's workspace holds no folder reports")
    build.workspaceEntries.removeAnythingAt(reports)
  }

  private def pushesRecordsWhetherAFileExistsAtTestsTxt(keyword: String => Unit, build: FixtureBuild): Unit = {
    keyword("StackSuite's test pushes records, when it starts, whether a file exists at tests.txt")
    build.stackSuite.recordWhetherAFileExistsWhenPushesStarts(testsTxt)
  }

  private def theBuildAlsoHasMunitTest(keyword: String => Unit, build: FixtureBuild): Unit = {
    keyword("the build also has the JVM test module munit.test, which tests with MUnit")
    build.addMunitTestModule()
  }

  Feature("Output files") {

    Scenario("The file holds the lines that stdout shows, without Mill's prefix", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-oHw", "-fHw", "tests.txt")(build.runTestCommandWithTicker)

        Then("the file tests.txt should hold the lines of the human-readable output on stdout, in the same order, each without Mill's prefix")
        withClue(result.debugString) {
          result.prefixedHumanReadableLines.filter(TestCommandResult.millPrefix.findPrefixOf(_).isDefined) should not be empty
          build.humanReadableOutputFile(testsTxt).lines shouldBe result.humanReadableLines
        }
      }
    }

    Scenario("A relative path whose folder does not exist is written below the build's workspace root", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        theWorkspaceHoldsNoFolderReports(And, build)
        val result = whenInvokedWith("-fH", "reports/tests.txt")(build.runTestCommand)

        Then("the file reports/tests.txt below the build's workspace root should hold the human-readable output")
        shouldHoldTheHumanReadableOutput(InFile(reports / "tests.txt"), build, result)
      }
    }

    Scenario("Under a bare -o, only the file holds the human-readable output", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-o", "-fH", "tests.txt")(build.runTestCommand)

        stdoutShouldHoldNoConsolidatedOutput(Then, result)
        theOutputShouldHoldTheHumanReadableOutput(And, InTestsTxt, build, result)
      }
    }

    Scenario("Each of two -fH files receives the human-readable output", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-fH", "tests.txt", "-fH", "other.txt")(build.runTestCommand)

        theOutputShouldHoldTheHumanReadableOutput(Then, InTestsTxt, build, result)
        theFileShouldHoldTheSameHumanReadableOutputAs(And, build, os.sub / "other.txt", testsTxt, result)
      }
    }

    Scenario("An -fH file receives the human-readable output beside an -fJ file's JSON output", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-fH", "tests.txt", "-fJ", "report.json")(build.runTestCommand)

        theOutputShouldHoldTheHumanReadableOutput(Then, InTestsTxt, build, result)
        theFileShouldHoldJsonOutputHoldingCoreTest(And, build, os.sub / "report.json", result)
      }
    }

    Scenario("Each of two -fJ files receives the JSON output", AreaTag.Json) {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-fJ", "report.json", "-fJ", "other.json")(build.runTestCommand)

        theFileShouldHoldJsonOutputHoldingCoreTest(Then, build, os.sub / "report.json", result)
        theFileShouldHoldJsonOutputHoldingCoreTest(And, build, os.sub / "other.json", result)
      }
    }

    Scenario("An -fH as the last argument fails the test command before any test starts", AreaTag.Arguments) {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-fH")(build.runTestCommand)

        theTestCommandShouldFail(Then, result, "saying that -fH takes a path", "-fH takes a path")
        neitherTestShouldHaveRun(And, build)
        stdoutShouldHoldNoConsolidatedOutput(And, result)
      }
    }

    Scenario("A file an earlier test command wrote is gone before the first test starts", AreaTag.Json) {
      withStackSuiteBuild { build =>
        givenTheBackground()
        theEntryExistsAt(And, build, fileAnEarlierTestCommandWrote, testsTxt)
        pushesRecordsWhetherAFileExistsAtTestsTxt(And, build)
        val result = whenInvokedWith("-fH", "tests.txt")(build.runTestCommand)

        Then("pushes should have recorded that no file existed at tests.txt")
        withClue(result.debugString) {
          build.markers should contain(StackSuiteSample.noFileExistedAt(testsTxt))
        }
      }
    }

    Scenario("A test module the test command cannot run leaves no file at the path", AreaTag.Json) {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        theEntryExistsAt(And, build, fileAnEarlierTestCommandWrote, testsTxt)
        theBuildAlsoHasMunitTest(And, build)
        val result = whenInvokedWith("munit.test", "-fH", "tests.txt")(build.runTestCommand)

        Then("no file should exist at tests.txt")
        withClue(result.debugString) {
          os.exists(build.workspace / testsTxt) shouldBe false
        }
      }
    }

    val obstaclesAtTestsTxt = Seq(
      EntryToCreate("a folder", None, (build, path) => build.workspaceEntries.makeFolder(path)),
      EntryToCreate(
        "a file that the test command has no permission to delete",
        Option.unless(scala.util.Properties.isWin)("a read-only file can be deleted from a writable folder outside Windows"),
        (build, path) => build.filesWithoutDeletePermission.write(path, leftOver)
      )
    )

    for (obstacle <- obstaclesAtTestsTxt) {
      Scenario(s"${obstacle.description.capitalize} at the -fH path fails the test command before any test starts", AreaTag.Json) {
        obstacle.whyItCannotExistHere.foreach(reason => cancel(reason))
        sharedStackSuiteBuild.use { build =>
          givenTheBackground()
          theEntryExistsAt(And, build, obstacle, testsTxt)
          val result = whenInvokedWith("-fH", "tests.txt")(build.runTestCommand)

          theTestCommandShouldFail(Then, result, "naming tests.txt", (build.workspace / testsTxt).toString)
          neitherTestShouldHaveRun(And, build)
          stdoutShouldHoldNoConsolidatedOutput(And, result)
        }
      }
    }

    Scenario("An -fH path inside a file fails the test command with the other outputs written", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        theEntryExistsAt(And, build, aFile, reports)
        val result = whenInvokedWith("-oH", "-fH", "reports/tests.txt", "-fJ", "report.json")(build.runTestCommand)

        theTestCommandShouldFail(Then, result, "naming reports/tests.txt", (build.workspace / reports / "tests.txt").toString)
        theFileShouldHoldJsonOutputHoldingCoreTest(And, build, os.sub / "report.json", result)
        theOutputShouldHoldTheHumanReadableOutput(And, OnStdout, build, result)
      }
    }

    val charactersOnAnFj = Seq("c", "w", "d")

    for (character <- charactersOnAnFj) {
      Scenario(s"An -fJ with the character $character writes the JSON output", AreaTag.Arguments) {
        sharedStackSuiteBuild.use { build =>
          givenTheBackground()
          val result = whenInvokedWith(s"-fJ$character", "report.json")(build.runTestCommand)

          theFileShouldHoldJsonOutputHoldingCoreTest(Then, build, os.sub / "report.json", result)
        }
      }
    }

    Scenario("-fJwd writes the JSON output that -fJ writes", AreaTag.Json) {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-fJwd", "report.json", "-fJ", "other.json")(build.runTestCommand)

        Then("the file report.json should hold the same JSON output as the file other.json")
        withClue(result.debugString) {
          os.read(build.workspace / "report.json") shouldBe os.read(build.workspace / "other.json")
        }
      }
    }
  }
}
