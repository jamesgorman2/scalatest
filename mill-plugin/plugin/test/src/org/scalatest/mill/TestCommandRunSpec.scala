package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.consolidation.ConsolidationState
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.mill.StubTestCommandBuild.jvmModule
import org.scalatest.mill.StubTestCommandBuild.scalaJsModule
import org.scalatest.wordspec.AnyWordSpec

final class TestCommandRunSpec extends AnyWordSpec with should.Matchers {

  private val workspaceRoot: Path = TestCommandUnderTest.workspaceRoot

  private val modulesFolder: Path = TestCommandUnderTest.modulesFolder

  private val checkWithoutThisRelease: ModuleCheck = ModuleCheck(Nil, Set.empty)

  private final class StepRecordingFileSystem(steps: TestCommandSteps) {

    val targetAt: (Path, OutputLetter) => ConsolidatedOutputTarget = (path, _) =>
      new ConsolidatedOutputTarget {

        def delete(): Either[TestCommandFailure, Unit] = {
          steps.takeWriting(s"delete ${path.getFileName}")
          Right(())
        }

        def write(writeOutput: (String => Unit) => Unit): Either[OutputFileNotWritten, Unit] = {
          writeOutput(_ => ())
          steps.takeWriting(s"write ${path.getFileName}")
          Right(())
        }
      }

    val clearedModuleFolder: ModuleName => Path = module => {
      steps.takeWriting(s"clear ${module.value}")
      modulesFolder.resolve(module.value)
    }
  }

  private def testCommandRecording(steps: TestCommandSteps): TestCommandUnderTest = {
    val fileSystem = new StepRecordingFileSystem(steps)
    new TestCommandUnderTest(new StubTestCommandBuild(Seq(jvmModule("core.test")), steps = steps), fileSystem.targetAt, fileSystem.clearedModuleFolder)
  }

  "A test command run" when {
    "its arguments do not parse" should {
      "fail on them before taking any other step" in {
        val steps = new TestCommandSteps
        val result = testCommandRecording(steps).execute("core.test", "-fJ")
        result shouldBe Left(TestCommandFailure.OutputPathMissing("-fJ"))
        steps.taken shouldBe empty
      }
    }

    "every selected module can run" should {
      "delete the output files, select the modules, check them, clear their folders, run them and write the outputs, in that order" in {
        val steps = new TestCommandSteps
        testCommandRecording(steps).execute("core.test", "-fJ", "report.json")
        steps.taken shouldBe Seq("delete report.json", "select the modules", "check core.test", "clear core.test", "run core.test", "write report.json")
      }

      "delete the output files, clear the module folders and write the outputs with writes allowed outside the command's folder" in {
        val steps = new TestCommandSteps
        testCommandRecording(steps).execute("core.test", "-fJ", "report.json")
        steps.writesTakenWhileAllowedAnywhere shouldBe Seq("delete report.json", "clear core.test", "write report.json")
      }

      "end the consolidation once the modules have run" in {
        val build = new StubTestCommandBuild(Seq(jvmModule("core.test")))
        new TestCommandUnderTest(build).execute("core.test")
        (build.consolidationStateWhileModulesRan, build.consolidationModulesRanWith.state) shouldBe ((ConsolidationState.Open, ConsolidationState.Ended))
      }

      "run each module in the folder that clearing it gave" in {
        val build = new StubTestCommandBuild(Seq(jvmModule("core.test"), jvmModule("util.test")))
        new TestCommandUnderTest(build, clearedModuleFolder = module => modulesFolder.resolve(s"cleared-${module.value}")).execute("core.test")
        build.ran.map(module => module.name -> module.folder) shouldBe Seq(
          ModuleName("core.test") -> modulesFolder.resolve("cleared-core.test"),
          ModuleName("util.test") -> modulesFolder.resolve("cleared-util.test")
        )
      }
    }

    "a selected module is a Scala.js module" should {
      val modules = Seq(scalaJsModule("js.test"), jvmModule("core.test"))

      "fail, giving that module the reason that it is not a JVM module" in {
        new TestCommandUnderTest(new StubTestCommandBuild(modules)).execute("core.test") shouldBe
          Left(TestCommandFailure.CannotRunModules(Seq(CannotRunReason.NotJvm(ModuleName("js.test"))), Nil))
      }

      "check only the JVM modules" in {
        val steps = new TestCommandSteps
        new TestCommandUnderTest(new StubTestCommandBuild(modules, steps = steps)).execute("core.test")
        steps.taken.filter(_.startsWith("check ")) shouldBe Seq("check core.test")
      }
    }

    "modules cannot run, and the checks of others fail" should {
      "list the reasons, and the failed checks, each sorted by module name" in {
        val build = new StubTestCommandBuild(
          Seq(scalaJsModule("js.test"), jvmModule("core.test"), jvmModule("util.test"), jvmModule("app.test")),
          checkFailures = Map(ModuleName("util.test") -> "util.test cannot resolve", ModuleName("app.test") -> "app.test cannot resolve"),
          checks = Map(ModuleName("core.test") -> checkWithoutThisRelease)
        )
        new TestCommandUnderTest(build).execute("core.test") shouldBe Left(
          TestCommandFailure.CannotRunModules(
            Seq(CannotRunReason.WithoutThisRelease(ModuleName("core.test")), CannotRunReason.NotJvm(ModuleName("js.test"))),
            Seq(FailedModuleCheck(ModuleName("app.test"), "app.test cannot resolve"), FailedModuleCheck(ModuleName("util.test"), "util.test cannot resolve"))
          )
        )
      }
    }

    "one module's check fails" should {
      val modules = Seq(jvmModule("alpha.test"), jvmModule("beta.test"))
      val checkFailures = Map(ModuleName("alpha.test") -> "alpha.test cannot resolve")

      "attach the check's failure to that module" in {
        val testCommand = new TestCommandUnderTest(new StubTestCommandBuild(modules, checkFailures = checkFailures))
        testCommand.execute("alpha.test", "-oHw")
        testCommand.stdoutUnderModule("alpha.test") shouldBe Seq("  *** MODULE ABORTED ***", "    alpha.test cannot resolve")
      }

      "still run the other modules" in {
        val testCommand = new TestCommandUnderTest(new StubTestCommandBuild(modules, checkFailures = checkFailures))
        testCommand.execute("alpha.test", "-oHw")
        testCommand.stdoutUnderModule("beta.test") shouldBe Seq("  [stdout] beta.test ran")
      }
    }

    "one module's run fails" should {
      "attach the run's failure to that module only" in {
        val testCommand = new TestCommandUnderTest(
          new StubTestCommandBuild(Seq(jvmModule("alpha.test"), jvmModule("beta.test")), runFailures = Map(ModuleName("alpha.test") -> "alpha.test does not compile"))
        )
        testCommand.execute("alpha.test", "-oHw")
        testCommand.stdoutWithoutSummaryLine shouldBe Seq(
          "[alpha.test]",
          "  [stdout] alpha.test ran",
          "  *** MODULE ABORTED ***",
          "    alpha.test does not compile",
          "[beta.test]",
          "  [stdout] beta.test ran"
        )
      }
    }

    "a module fails" should {
      val newBuild = () => new StubTestCommandBuild(Seq(jvmModule("alpha.test")), runFailures = Map(ModuleName("alpha.test") -> "alpha.test does not compile"))

      "fail naming the module, where the outputs are written" in {
        new TestCommandUnderTest(newBuild()).execute("alpha.test", "-fJ", "report.json") shouldBe
          Left(TestCommandFailure.ModulesFailed(Seq(ModuleName("alpha.test"))))
      }

      "fail on the outputs, where they cannot be written" in {
        val unwritable = new RecordingOutputTargets(unwritable = Set(workspaceRoot.resolve("report.json")))
        new TestCommandUnderTest(newBuild(), unwritable.at).execute("alpha.test", "-fJ", "report.json") should matchPattern {
          case Left(TestCommandFailure.OutputFilesNotWritten(_)) =>
        }
      }
    }

    "no module fails, and the outputs are written" should {
      "succeed" in {
        new TestCommandUnderTest(new StubTestCommandBuild(Seq(jvmModule("alpha.test")))).execute("alpha.test", "-fJ", "report.json") shouldBe Right(())
      }
    }
  }
}
