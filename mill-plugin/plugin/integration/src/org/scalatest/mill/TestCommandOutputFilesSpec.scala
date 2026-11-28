package org.scalatest.mill

import java.nio.file.Files
import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag

final class TestCommandOutputFilesSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with StackSuiteFixture {

  private val leftOver: String = "left over"

  private val noFileExisted: String = "no file existed at tests.txt"

  private def givenAFileAnEarlierTestCommandWrote(build: FixtureBuild): Unit = {
    And("a file that an earlier test command wrote exists at tests.txt")
    os.write(build.workspace / "tests.txt", leftOver)
  }

  private def andPushesRecordsWhetherAFileExistsAtTestsTxt(build: FixtureBuild): Unit = {
    And("StackSuite's test pushes records, when it starts, whether a file exists at tests.txt")
    val pushesMarkerLine = """    Files.write(markers.resolve("StackSuite.pushes"), Array.emptyByteArray)"""
    val recordingLines = Seq(
      pushesMarkerLine,
      """    val testsFile = Paths.get(sys.env("MILL_WORKSPACE_ROOT"), "tests.txt")""",
      s"""    val testsFileState = if (Files.exists(testsFile)) "a file existed at tests.txt" else "$noFileExisted"""",
      """    Files.write(markers.resolve(testsFileState), Array.emptyByteArray)"""
    )
    build.replaceInSample("StackSuite.scala", pushesMarkerLine, recordingLines.mkString("\n"))
  }

  private def andTheBuildAlsoHasMunitTest(build: FixtureBuild): Unit = {
    And("the build also has the JVM test module munit.test, which tests with MUnit")
    val munitModule = Seq(
      "object munit extends ScalaModule {",
      "  def scalaVersion = \"3.3.8\"",
      "",
      "  object test extends ScalaTests, TestModule.Munit {",
      "    def mvnDeps = Seq(mvn\"org.scalameta::munit::1.2.4\")",
      "  }",
      "}"
    )
    build.appendToBuild(munitModule.mkString("\n"))
  }

  private def withAFileTheTestCommandHasNoPermissionToDeleteAtTestsTxt[A](build: FixtureBuild)(scenario: => A): A = {
    And("a file that the test command has no permission to delete exists at tests.txt")
    val testsFile = (build.workspace / "tests.txt").toNIO
    Files.writeString(testsFile, leftOver)
    Files.setAttribute(testsFile, "dos:readonly", true)
    try {
      scenario
    } finally {
      Files.setAttribute(testsFile, "dos:readonly", false)
    }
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
          os.read.lines(build.workspace / "tests.txt") shouldBe humanReadableLinesOnStdout(result)
        }
      }
    }

    Scenario("A relative path whose folder does not exist is written below the build's workspace root", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        And("the build's workspace holds no folder reports")
        os.exists(build.workspace / "reports") shouldBe false
        val result = whenInvokedWith("-fH", "reports/tests.txt")(build.runTestCommand)

        theFileShouldHoldTheHumanReadableOutput(Then, build, os.sub / "reports" / "tests.txt", result)
      }
    }

    Scenario("Under a bare -o, only the file holds the human-readable output", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val result = whenInvokedWith("-o", "-fH", "tests.txt")(build.runTestCommand)

        stdoutShouldHoldNoConsolidatedOutput(Then, result)
        theFileShouldHoldTheHumanReadableOutput(And, build, os.sub / "tests.txt", result)
      }
    }

    Scenario("Each of two -fH files receives the human-readable output", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val result = whenInvokedWith("-fH", "tests.txt", "-fH", "other.txt")(build.runTestCommand)

        theFileShouldHoldTheHumanReadableOutput(Then, build, os.sub / "tests.txt", result)
        And("the file other.txt should hold the same human-readable output as the file tests.txt")
        withClue(result.debugString) {
          os.read(build.workspace / "other.txt") shouldBe os.read(build.workspace / "tests.txt")
        }
      }
    }

    Scenario("An -fH file receives the human-readable output beside an -fJ file's JSON output", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val result = whenInvokedWith("-fH", "tests.txt", "-fJ", "report.json")(build.runTestCommand)

        theFileShouldHoldTheHumanReadableOutput(Then, build, os.sub / "tests.txt", result)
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
      withFixtureBuild(FixtureName.arguments) { build =>
        givenStackSuite()
        build.addSuites("StackSuite")
        givenAFileAnEarlierTestCommandWrote(build)
        andPushesRecordsWhetherAFileExistsAtTestsTxt(build)
        val result = whenInvokedWith("-fH", "tests.txt")(build.runTestCommand)

        Then("pushes should have recorded that no file existed at tests.txt")
        withClue(result.debugString) {
          build.markers should contain(noFileExisted)
        }
      }
    }

    Scenario("A test module the test command cannot run leaves no file at the path", AreaTag.Json) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        givenAFileAnEarlierTestCommandWrote(build)
        andTheBuildAlsoHasMunitTest(build)
        val result = whenInvokedWith("munit.test", "-fH", "tests.txt")(build.runTestCommand)

        Then("no file should exist at tests.txt")
        withClue(result.debugString) {
          os.exists(build.workspace / "tests.txt") shouldBe false
        }
      }
    }

    Scenario("A folder at the -fH path fails the test command before any test starts", AreaTag.Json) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        And("a folder exists at tests.txt")
        os.makeDir(build.workspace / "tests.txt")
        val result = whenInvokedWith("-fH", "tests.txt")(build.runTestCommand)

        thenTheTestCommandShouldFail(result, "naming tests.txt", (build.workspace / "tests.txt").toString)
        andNeitherTestShouldHaveRun(build)
        stdoutShouldHoldNoConsolidatedOutput(And, result)
      }
    }

    Scenario("A file that the test command has no permission to delete at the -fH path fails the test command before any test starts", AreaTag.Json) {
      assume(scala.util.Properties.isWin, "a read-only file can be deleted from a writable folder outside Windows")
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        withAFileTheTestCommandHasNoPermissionToDeleteAtTestsTxt(build) {
          val result = whenInvokedWith("-fH", "tests.txt")(build.runTestCommand)

          thenTheTestCommandShouldFail(result, "naming tests.txt", (build.workspace / "tests.txt").toString)
          andNeitherTestShouldHaveRun(build)
          stdoutShouldHoldNoConsolidatedOutput(And, result)
        }
      }
    }

    Scenario("An -fH path inside a file fails the test command with the other outputs written", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        And("a file exists at reports")
        os.write(build.workspace / "reports", "a file")
        val result = whenInvokedWith("-oH", "-fH", "reports/tests.txt", "-fJ", "report.json")(build.runTestCommand)

        thenTheTestCommandShouldFail(result, "naming reports/tests.txt", (build.workspace / "reports" / "tests.txt").toString)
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
