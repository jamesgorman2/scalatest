package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutputFilesSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with BuildSteps
    with ScalatestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private def pushesRecordsWhetherAFileExistsAt(keyword: String => Unit, world: ScalatestCommandWorld, file: String): Unit = {
    keyword(s"StackSuite's test pushes records, when it starts, whether a file exists at $file")
    val recording = SampleTest("pushes", checksFile = Some(world.files.pathOf(file).toString))
    world.build.changeTestModule("core.test")(_.copy(suites = Seq(stackSuite.copy(tests = Seq(recording)))))
  }

  private def pushesShouldHaveRecordedThatNoFileExistedAt(keyword: String => Unit, world: ScalatestCommandWorld, run: CommandRun, file: String): Unit = {
    keyword(s"pushes should have recorded that no file existed at $file")
    val path = world.files.pathOf(file).toString
    run.stdoutWithoutColourOrIndent.filter(_.contains(path)) shouldBe Seq(s"[stdout] $path does not exist")
  }

  private def theBuildAlsoHasMunitTest(keyword: String => Unit, world: ScalatestCommandWorld): Unit = {
    keyword("the build also has the JVM test module munit.test, which tests with MUnit")
    world.build.addTestModule("munit.test", ScenarioTestModule(dependencies = Nil))
  }

  Feature("Output files") {

    Scenario("Under a bare -o, only the file holds the human-readable output") {
      ScalatestCommandWorld.within { world =>
        givenTheBackground(world)
        val run = whenInvokedWith(world)("-o", "-fH", "tests.txt")

        stdoutShouldHoldNoConsolidatedOutput(Then, run)
        theFileShouldHoldTheHumanReadableOutput(And, world, "tests.txt")
      }
    }

    Scenario("Each of two -fH files receives the human-readable output") {
      ScalatestCommandWorld.within { world =>
        givenTheBackground(world)
        whenInvokedWith(world)("-fH", "tests.txt", "-fH", "other.txt")

        theFileShouldHoldTheHumanReadableOutput(Then, world, "tests.txt")
        theFileShouldHoldTheSameHumanReadableOutputAs(And, world, "other.txt", "tests.txt")
      }
    }

    Scenario("An -fH as the last argument fails scalatest/test before any test starts") {
      ScalatestCommandWorld.within { world =>
        givenTheBackground(world)
        val run = whenInvokedWith(world)("-fH")

        millShouldReportScalatestTestFailed(Then, run, "saying that -f takes a path", "scalatest/test: -f must be followed by a path")
        neitherTestShouldHaveRun(And, world)
        stdoutShouldHoldNoConsolidatedOutput(And, run)
      }
    }

    Scenario("A file an earlier evaluation of scalatest/test wrote is gone before the first test starts") {
      ScalatestCommandWorld.within { world =>
        givenTheBackground(world)
        aFileAnEarlierEvaluationOfScalatestTestWroteExistsAt(And, world, "tests.txt")
        pushesRecordsWhetherAFileExistsAt(And, world, "tests.txt")
        val run = whenInvokedWith(world)("-fH", "tests.txt")

        pushesShouldHaveRecordedThatNoFileExistedAt(Then, world, run, "tests.txt")
      }
    }

    Scenario("A test module scalatest/test cannot run leaves no file at the path") {
      ScalatestCommandWorld.within { world =>
        givenTheBackground(world)
        aFileAnEarlierEvaluationOfScalatestTestWroteExistsAt(And, world, "tests.txt")
        theBuildAlsoHasMunitTest(And, world)
        whenInvokedWith(world)("munit.test", "-fH", "tests.txt")

        Then("no file should exist at tests.txt")
        world.files.exists("tests.txt") shouldBe false
      }
    }

    Scenario("An -fH path with a parent folder that is a file fails scalatest/test before any test starts") {
      ScalatestCommandWorld.within { world =>
        givenTheBackground(world)
        aFileExistsAt(And, world, "reports")
        val run = whenInvokedWith(world)("-oH", "-fH", "reports/tests.txt", "-fJ", "report.json")

        millShouldReportScalatestTestFailed(
          Then,
          run,
          "naming reports/tests.txt and the file reports",
          world.files.pathOf("reports/tests.txt").toString,
          s"${ world.files.pathOf("reports") } is a file"
        )
        neitherTestShouldHaveRun(And, world)
        stdoutShouldHoldNoConsolidatedOutput(And, run)
      }
    }

    Scenario("An -fJ with the character c writes the JSON output") {
      ScalatestCommandWorld.within { world =>
        givenTheBackground(world)
        whenInvokedWith(world)("-fJc", "report.json")

        theFileShouldHoldJsonOutputHoldingCoreTest(Then, world, "report.json")
      }
    }
  }
}
