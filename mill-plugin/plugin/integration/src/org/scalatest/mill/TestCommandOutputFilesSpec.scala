package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.HumanReadableOutputFile.testsTxt
import org.scalatest.mill.HumanReadableOutputPlace.InFile
import org.scalatest.mill.HumanReadableOutputPlace.OnStdout
import org.scalatest.mill.tags.AreaTag

final class TestCommandOutputFilesSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with StackSuiteFixture {

  private val leftOver: String = "left over"

  private val reports: os.SubPath = os.sub / "reports"

  private val inReportsTestsTxt: HumanReadableOutputPlace = InFile(reports / "tests.txt")

  private final case class EntryToCreate(description: String, create: (FixtureBuild, os.SubPath) => Unit)

  private def fileHolding(text: String, description: String): EntryToCreate =
    EntryToCreate(description, (build, path) => build.workspaceEntries.writeFile(path, text))

  private val fileAnEarlierTestCommandWrote: EntryToCreate = fileHolding(leftOver, description = "a file that an earlier test command wrote")

  private val aFile: EntryToCreate = fileHolding("a file", description = "a file")

  private val aFolder: EntryToCreate = EntryToCreate("a folder", (build, path) => build.workspaceEntries.makeFolder(path))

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

    Scenario("A relative path whose folder does not exist is written below the build's workspace root", inReportsTestsTxt.areaTags*) {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        theWorkspaceHoldsNoFolderReports(And, build)
        val result = whenInvokedWith("-fH", "reports/tests.txt")(build.runTestCommand)

        Then("the file reports/tests.txt below the build's workspace root should hold the human-readable output")
        shouldHoldTheHumanReadableOutput(inReportsTestsTxt, build, result)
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

    Scenario("A folder at the -fH path fails the test command before any test starts", AreaTag.Json) {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        theEntryExistsAt(And, build, aFolder, testsTxt)
        val result = whenInvokedWith("-fH", "tests.txt")(build.runTestCommand)

        theTestCommandShouldFail(Then, result, "naming tests.txt", (build.workspace / testsTxt).toString)
        neitherTestShouldHaveRun(And, build)
        stdoutShouldHoldNoConsolidatedOutput(And, result)
      }
    }

    Scenario("An -fH path inside a file fails the test command with the other outputs written", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        theEntryExistsAt(And, build, aFile, reports)
        val result = whenInvokedWith("-oH", "-fH", "reports/tests.txt", "-fJ", "report.json")(build.runTestCommand)

        theTestCommandShouldFail(Then, result, "naming reports/tests.txt", (build.workspace / reports / "tests.txt").toString)
        theFileShouldHoldJsonOutputHoldingCoreTest(And, build, os.sub / "report.json", result)
        placeShouldHoldTheHumanReadableOutput(And, OnStdout, build, result)
      }
    }
  }
}
