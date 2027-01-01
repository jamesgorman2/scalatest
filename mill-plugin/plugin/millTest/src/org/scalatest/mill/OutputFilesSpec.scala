package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.output.ProgressOutput

final class OutputFilesSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with BuildSteps
    with ScalatestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private val coreTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("core.test"), TestClassName("core.LedgerSpec"))

  private val progressFile: os.SubPath = os.sub / "progress.txt"

  /** Runs `scalatest/test` on `core.test`, writing progress output to `progress.txt`, until its only test class starts. */
  private def withRunningTestClass(otherArguments: String*)(test: (InMemoryBuild, InMemoryTestWorker) => Unit): Unit =
    InMemoryBuild.within(coreTest) { build =>
      runChecksWritingProgress(build, otherArguments*)
      test(build, build.startFirstTestClass(coreTest.name))
    }

  private def runChecksWritingProgress(build: InMemoryBuild, otherArguments: String*): Unit = {
    build.startScalatestTest(Seq(coreTest.name.value, "-fP", progressFile.toString) ++ otherArguments*)
    build.runChecks()
  }

  /**
   * Call this only where the next tick writes to the file: the counts have changed since its last line, and that line is the
   * discovery message or is at least 1 second old.
   */
  private def failToWriteProgress(build: InMemoryBuild): Unit = {
    build.breakFile(progressFile)
    build.advance(ProgressOutput.shortestGap)
  }

  private def progressCouldNoLongerBeWritten(keyword: String => Unit, build: InMemoryBuild): Unit = {
    keyword("`progress.txt` could no longer be written while the tests ran")
    failToWriteProgress(build)
  }

  private def whenTheLastModuleEnds(build: InMemoryBuild): CommandRun = {
    When("the last module ends")
    build.finish()
  }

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

    Scenario("The progress of an earlier evaluation is gone before the first test starts") {
      InMemoryBuild.within(coreTest) { build =>
        Given("`progress.txt` holds the progress of an earlier evaluation of `scalatest/test`")
        val earlierProgress = "Suites: 3/3: 3 succeeded. Tests: 9/9: 9 succeeded"
        build.addFile(progressFile, earlierProgress)

        When("Priya runs `scalatest/test`, writing progress output to `progress.txt`")
        runChecksWritingProgress(build)

        Then("`progress.txt` should not hold the earlier progress when the first test starts")
        build.startFirstTestClass(coreTest.name).startNextTest()
        build.linesOf(progressFile) should not contain earlierProgress
      }
    }

    Scenario("A progress file that cannot be created fails `scalatest/test` before any test starts") {
      InMemoryBuild.within(coreTest) { build =>
        Given("`reports/progress.txt` cannot be created")
        build.breakFile(os.sub / "reports" / "progress.txt")

        When("Priya runs `scalatest/test` with an output of each kind, writing progress output to `reports/progress.txt`")
        // The files before `reports/progress.txt` are created first, and must then be deleted.
        val outputs = Seq("-oHP", "-fHP", "both.txt", "-fPt", "dots.txt", "-fP", "reports/progress.txt", "-fJ", "report.json")
        build.startScalatestTest(coreTest.name.value +: outputs*)
        val run = build.finish()

        Then("`scalatest/test` should fail, naming `reports/progress.txt`")
        failureMessageOf(run) should include((os.rel / "reports" / "progress.txt").toNIO.toString)

        And("no test should start")
        build.selectedModule(coreTest.name).testClassesStarted shouldBe empty

        And("no progress, human-readable or JSON output should be written")
        run.stdout shouldBe empty
        Seq("both.txt", "dots.txt", "report.json").filter(file => build.hasWritten(os.sub / file)) shouldBe empty
      }
    }

    Scenario("The tests go on after a progress file can no longer be written, even when halting on failure") {
      InMemoryBuild.within(coreTest) { build =>
        Given("Priya is running the tests, halting on failure")
        runChecksWritingProgress(build, "--halt-on-failure")

        And("2 tests have not started")
        // The launch of the test worker changes the counts, but does not start the only test class.
        build.launchTestWorkers(coreTest.name)

        When("`progress.txt` can no longer be written")
        failToWriteProgress(build)

        Then("both tests should run")
        build.finish().stdoutWithoutColourOrIndent.last should endWith("Tests: 2/2: 2 succeeded")
      }
    }

    Scenario("A failure names a failed module as well as a progress file that could not be written whole") {
      withRunningTestClass() { (build, worker) =>
        Given("a test of `core.test` failed")
        worker.fail(worker.startNextTest())

        progressCouldNoLongerBeWritten(And, build)

        val run = whenTheLastModuleEnds(build)

        Then("`scalatest/test` should fail, naming `core.test`")
        run.testModulesNamedInFailure shouldBe Seq("core.test")

        And("the failure should name `progress.txt`")
        failureMessageOf(run) should include("progress.txt")
      }
    }

    Scenario("A progress file that could not be written whole fails `scalatest/test` even if every test succeeded") {
      withRunningTestClass() { (build, worker) =>
        Given("every test succeeded")
        worker.finishTestClass()

        progressCouldNoLongerBeWritten(And, build)

        val run = whenTheLastModuleEnds(build)

        Then("`scalatest/test` should fail, naming `progress.txt`")
        failureMessageOf(run) should include("progress.txt")
      }
    }

    Scenario("A progress file that could not be written whole is deleted") {
      withRunningTestClass() { (build, _) =>
        progressCouldNoLongerBeWritten(Given, build)

        whenTheLastModuleEnds(build)

        Then("`progress.txt` should not exist")
        build.hasWritten(progressFile) shouldBe false
      }
    }

    Scenario("Every other output is written after a progress file fails") {
      withRunningTestClass("-fH", "tests.txt") { (build, _) =>
        Given("Priya also chose human-readable output for `tests.txt`")

        progressCouldNoLongerBeWritten(And, build)

        whenTheLastModuleEnds(build)

        Then("`tests.txt` should hold the human-readable output")
        OutputText.withoutColourOrIndent(build.linesOf(os.sub / "tests.txt")) should contain allOf ("LedgerSpec:", "- the first test")
      }
    }
  }
}
