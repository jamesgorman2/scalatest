package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.mill.RecordingTestCommandBuild.jvmModule
import org.scalatest.mill.RecordingTestCommandBuild.scalaJsModule
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.mutable
import scala.util.control.NonFatal

final class TestCommandRunSpec extends AnyWordSpec with should.Matchers {

  private val modulesFolder: Path = TestCommandUnderTest.modulesFolder

  private val checkWithoutThisRelease: ModuleCheck = ModuleCheck(Nil, Set.empty)

  private final class StepRecordingFileSystem(steps: RecordedSteps) {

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

  /**
   * A build that enters the run of each module, core.test alone, with `body`, keeps what each module's run rethrows,
   * and gives `failure` as every module's failure.
   */
  private final class BuildEnteringEachModuleRun(body: () => Unit, failure: Option[String])
      extends ForwardingTestCommandBuild(new RecordingTestCommandBuild(Seq(jvmModule("core.test")))) {

    private val rethrownExceptions = mutable.Buffer.empty[Throwable]

    def rethrown: Seq[Throwable] = rethrownExceptions.toSeq

    override def run(moduleRuns: Seq[ModuleRun[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): RunnableModule[Unit] => Option[String] = {
      moduleRuns.foreach { moduleRun =>
        try {
          moduleRun.enter(body())
        } catch {
          case NonFatal(thrown) => rethrownExceptions += thrown
        }
      }
      _ => failure
    }
  }

  private def testCommandRecording(steps: RecordedSteps): TestCommandUnderTest = {
    val fileSystem = new StepRecordingFileSystem(steps)
    new TestCommandUnderTest(new RecordingTestCommandBuild(Seq(jvmModule("core.test")), steps = steps), fileSystem.targetAt, fileSystem.clearedModuleFolder)
  }

  "A test command run" when {
    "its arguments do not parse" should {
      "fail on them before taking any other step" in {
        val steps = new RecordedSteps
        val result = testCommandRecording(steps).execute("core.test", "-fJ")
        result shouldBe Left(TestCommandFailure.OutputPathMissing("-fJ"))
        steps.taken shouldBe empty
      }
    }

    "every selected module can run" should {
      "delete the output files, select the modules, check them, clear their folders, run them and write the outputs, in that order" in {
        val steps = new RecordedSteps
        testCommandRecording(steps).execute("core.test", "-fJ", "report.json")
        steps.taken shouldBe Seq("delete report.json", "select the modules", "check core.test", "clear core.test", "run core.test", "write report.json")
      }

      "delete the output files, clear the module folders and write the outputs with writes allowed outside the command's folder" in {
        val steps = new RecordedSteps
        testCommandRecording(steps).execute("core.test", "-fJ", "report.json")
        steps.writesTakenWhileAllowedAnywhere shouldBe Seq("delete report.json", "clear core.test", "write report.json")
      }

      "run each module in the folder that clearing it gave" in {
        val build = new RecordingTestCommandBuild(Seq(jvmModule("core.test"), jvmModule("util.test")))
        new TestCommandUnderTest(build, clearedModuleFolder = module => modulesFolder.resolve(s"cleared-${module.value}")).execute("core.test", "util.test")
        build.ran.map(module => module.name -> module.folder) shouldBe Seq(
          ModuleName("core.test") -> modulesFolder.resolve("cleared-core.test"),
          ModuleName("util.test") -> modulesFolder.resolve("cleared-util.test")
        )
      }
    }

    "a selected module is a Scala.js module" should {
      val modules = Seq(scalaJsModule("js.test"), jvmModule("core.test"))

      "fail, giving that module the reason that it is not a JVM module" in {
        new TestCommandUnderTest(new RecordingTestCommandBuild(modules)).execute("js.test", "core.test") shouldBe
          Left(TestCommandFailure.CannotRunModules(Seq(CannotRunReason.NotJvm(ModuleName("js.test"))), Nil))
      }

      "check only the JVM modules" in {
        val steps = new RecordedSteps
        new TestCommandUnderTest(new RecordingTestCommandBuild(modules, steps = steps)).execute("js.test", "core.test")
        steps.taken.filter(_.startsWith("check ")) shouldBe Seq("check core.test")
      }
    }

    "modules cannot run, and the checks of others fail" should {
      "list the reasons, and the failed checks, each sorted by module name" in {
        val build = new RecordingTestCommandBuild(
          Seq(scalaJsModule("js.test"), jvmModule("core.test"), jvmModule("util.test"), jvmModule("app.test")),
          checkFailures = Map(ModuleName("util.test") -> "util.test cannot resolve", ModuleName("app.test") -> "app.test cannot resolve"),
          checks = Map(ModuleName("core.test") -> checkWithoutThisRelease)
        )
        new TestCommandUnderTest(build).execute("js.test", "core.test", "util.test", "app.test") shouldBe Left(
          TestCommandFailure.CannotRunModules(
            Seq(CannotRunReason.WithoutThisRelease(ModuleName("core.test")), CannotRunReason.NotJvm(ModuleName("js.test"))),
            Seq(FailedModuleCheck(ModuleName("app.test"), "app.test cannot resolve"), FailedModuleCheck(ModuleName("util.test"), "util.test cannot resolve"))
          )
        )
      }
    }

    "a module fails" should {
      "fail naming the module, where the outputs are written" in {
        val build = new RecordingTestCommandBuild(Seq(jvmModule("alpha.test")), runFailures = Map(ModuleName("alpha.test") -> "alpha.test does not compile"))
        new TestCommandUnderTest(build).execute("alpha.test", "-fJ", "report.json") shouldBe
          Left(TestCommandFailure.ModulesFailed(Seq(ModuleName("alpha.test"))))
      }
    }

    "a module's tests throw" should {
      "fail, giving what they threw as the module's failure" in {
        val outputTargets = new RecordingOutputTargets
        val build = new BuildEnteringEachModuleRun(() => throw new IllegalStateException("core.test's tests broke"), failure = None)
        new TestCommandUnderTest(build, outputTargets.at).execute("core.test", "-fJ", "report.json")
        val json = JsonOutputRoot.read(outputTargets.written(TestCommandUnderTest.workspaceRoot.resolve("report.json")))
        json.moduleNode(ModuleName("core.test")).failureMessages shouldBe Seq("core.test's tests broke")
      }

      "rethrow what they threw to the build" in {
        val thrown = new IllegalStateException("core.test's tests broke")
        val build = new BuildEnteringEachModuleRun(() => throw thrown, failure = None)
        new TestCommandUnderTest(build).execute("core.test")
        build.rethrown shouldBe Seq(thrown)
      }
    }

    "a module's tests ran, and the build gives a failure for the module" should {
      "not give the module that failure" in {
        val build = new BuildEnteringEachModuleRun(() => (), failure = Some("core.test.compile Compilation failed"))
        new TestCommandUnderTest(build).execute("core.test") shouldBe Right(())
      }
    }

    "the stdout writer throws" should {
      "write every output file before the exception escapes" in {
        val outputTargets = new RecordingOutputTargets
        val testCommand = new TestCommandUnderTest(
          new RecordingTestCommandBuild(Seq(jvmModule("alpha.test"))),
          outputTargets.at,
          writeStdout = _ => throw new IllegalStateException("a defect in the stdout writer")
        )
        an[IllegalStateException] should be thrownBy testCommand.execute("alpha.test", "-fH", "report.txt", "-fJ", "report.json")
        outputTargets.written.keySet shouldBe Set(TestCommandUnderTest.workspaceRoot.resolve("report.txt"), TestCommandUnderTest.workspaceRoot.resolve("report.json"))
      }
    }

    "no module fails, and the outputs are written" should {
      "succeed" in {
        new TestCommandUnderTest(new RecordingTestCommandBuild(Seq(jvmModule("alpha.test")))).execute("alpha.test", "-fJ", "report.json") shouldBe Right(())
      }
    }
  }
}
