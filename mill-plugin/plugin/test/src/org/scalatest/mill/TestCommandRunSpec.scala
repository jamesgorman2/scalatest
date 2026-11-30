package org.scalatest.mill

import java.nio.file.Path
import java.time.Instant
import org.scalatest.Inside
import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ConsolidationState
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.mutable

final class TestCommandRunSpec extends AnyWordSpec with should.Matchers with Inside {

  private val workspaceRoot: Path = Path.of("workspace").toAbsolutePath

  private val modulesFolder: Path = workspaceRoot.resolve("out").resolve("modules")

  private def jvmModule(name: String): SelectedModule[Unit] = SelectedModule((), ModuleName(name), isJvm = true)

  private def scalaJsModule(name: String): SelectedModule[Unit] = SelectedModule((), ModuleName(name), isJvm = false)

  private val runnableCheck: ModuleCheck = ModuleCheck(Nil, Set(ResolvedDependency.forkCoreOfThisRelease))

  private val checkWithoutThisRelease: ModuleCheck = ModuleCheck(Nil, Set.empty)

  private final class Steps {

    private val takenSteps = mutable.Buffer.empty[String]
    private val writingStepsAllowedAnywhere = mutable.Buffer.empty[String]
    private var writesAllowedAnywhere = false

    def taken: Seq[String] = takenSteps.toSeq

    /** The steps that write to the file system, taken while the build allowed writes outside the command's folder. */
    def writesTakenWhileAllowedAnywhere: Seq[String] = writingStepsAllowedAnywhere.toSeq

    def take(step: String): Unit = takenSteps += step

    def takeWriting(step: String): Unit = {
      take(step)
      if (writesAllowedAnywhere) {
        writingStepsAllowedAnywhere += step
      }
    }

    def allowingWritesAnywhere[A](write: => A): A = {
      val allowedBefore = writesAllowedAnywhere
      writesAllowedAnywhere = true
      try {
        write
      } finally {
        writesAllowedAnywhere = allowedBefore
      }
    }
  }

  private final class StubBuild(
      modules: Seq[SelectedModule[Unit]],
      checkFailures: Map[ModuleName, String] = Map.empty,
      checks: Map[ModuleName, ModuleCheck] = Map.empty,
      runFailures: Map[ModuleName, String] = Map.empty,
      steps: Steps = new Steps
  ) extends TestCommandBuild[Unit] {

    private val ranModules = mutable.Buffer.empty[RunnableModule[Unit]]
    private val consolidationsRun = mutable.Buffer.empty[(Consolidation, ConsolidationState)]

    def ran: Seq[RunnableModule[Unit]] = ranModules.toSeq

    def consolidationModulesRanWith: Consolidation = consolidationsRun.head._1

    def consolidationStateWhileModulesRan: ConsolidationState = consolidationsRun.head._2

    def select(moduleSelectors: Seq[ModuleSelectorArgument]): Either[TestCommandFailure, SelectedModules[Unit]] = {
      steps.take("select the modules")
      Right(SelectedModules(modules, Vector.empty))
    }

    def check(modules: Seq[SelectedModule[Unit]]): SelectedModule[Unit] => Either[String, ModuleCheck] = {
      modules.foreach(module => steps.take(s"check ${module.name.value}"))
      module => checkFailures.get(module.name).toLeft(checks.getOrElse(module.name, runnableCheck))
    }

    def run(modules: Seq[RunnableModule[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): RunnableModule[Unit] => Option[String] = {
      modules.foreach { module =>
        steps.take(s"run ${module.name.value}")
        consolidation.addModuleOutput(module.name, CapturedLine.Stdout(s"${module.name.value} ran"))
      }
      ranModules ++= modules
      consolidationsRun += consolidation -> consolidation.state
      module => runFailures.get(module.name)
    }

    def allowingWritesAnywhere[A](write: => A): A = steps.allowingWritesAnywhere(write)
  }

  private final class StepRecordingFileSystem(steps: Steps) {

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

  private final class TestCommandUnderTest(
      build: TestCommandBuild[Unit],
      outputTargetAt: (Path, OutputLetter) => ConsolidatedOutputTarget = new RecordingOutputTargets().at,
      clearedModuleFolder: ModuleName => Path = module => modulesFolder.resolve(module.value)
  ) {

    private val stdoutLines = mutable.Buffer.empty[String]

    def this(build: TestCommandBuild[Unit], fileSystem: StepRecordingFileSystem) =
      this(build, fileSystem.targetAt, fileSystem.clearedModuleFolder)

    def execute(arguments: String*): Either[TestCommandFailure, Unit] =
      new TestCommandRun(build, workspaceRoot, outputTargetAt, clearedModuleFolder, line => stdoutLines += line, BuildTool("Mill", "1.3.1"), "\n", () => Instant.EPOCH)
        .execute(arguments)

    /** The human-readable output written to stdout, without colour, given `-oHw`, without its summary line. */
    def stdoutWithoutSummaryLine: Seq[String] = stdoutLines.toSeq.dropRight(1)

    /** The lines under the module's line in the human-readable output written to stdout, given `-oHw`. */
    def stdoutUnderModule(module: String): Seq[String] =
      stdoutLines.toSeq.dropWhile(_ != s"[$module]").drop(1).takeWhile(_.startsWith(" "))
  }

  "A test command run" when {
    "its arguments do not parse" should {
      "fail on them before taking any other step" in {
        val steps = new Steps
        val result = new TestCommandUnderTest(new StubBuild(Seq(jvmModule("core.test")), steps = steps), new StepRecordingFileSystem(steps))
          .execute("core.test", "-fJ")
        result shouldBe Left(TestCommandFailure.OutputPathMissing("-fJ"))
        steps.taken shouldBe empty
      }
    }

    "every selected module can run" should {
      "delete the output files, select the modules, check them, clear their folders, run them and write the outputs, in that order" in {
        val steps = new Steps
        new TestCommandUnderTest(new StubBuild(Seq(jvmModule("core.test")), steps = steps), new StepRecordingFileSystem(steps))
          .execute("core.test", "-fJ", "report.json")
        steps.taken shouldBe Seq("delete report.json", "select the modules", "check core.test", "clear core.test", "run core.test", "write report.json")
      }

      "delete the output files, clear the module folders and write the outputs with writes allowed outside the command's folder" in {
        val steps = new Steps
        new TestCommandUnderTest(new StubBuild(Seq(jvmModule("core.test")), steps = steps), new StepRecordingFileSystem(steps))
          .execute("core.test", "-fJ", "report.json")
        steps.writesTakenWhileAllowedAnywhere shouldBe Seq("delete report.json", "clear core.test", "write report.json")
      }

      "end the consolidation once the modules have run" in {
        val build = new StubBuild(Seq(jvmModule("core.test")))
        new TestCommandUnderTest(build).execute("core.test")
        (build.consolidationStateWhileModulesRan, build.consolidationModulesRanWith.state) shouldBe ((ConsolidationState.Open, ConsolidationState.Ended))
      }

      "run each module in the folder that clearing it gave" in {
        val build = new StubBuild(Seq(jvmModule("core.test"), jvmModule("util.test")))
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
        new TestCommandUnderTest(new StubBuild(modules)).execute("core.test") shouldBe
          Left(TestCommandFailure.CannotRunModules(Seq(CannotRunReason.NotJvm(ModuleName("js.test"))), Nil))
      }

      "check only the JVM modules" in {
        val failingEveryCheck = Map(ModuleName("js.test") -> "js.test cannot resolve", ModuleName("core.test") -> "core.test cannot resolve")
        val result = new TestCommandUnderTest(new StubBuild(modules, checkFailures = failingEveryCheck)).execute("core.test")
        inside(result) { case Left(TestCommandFailure.CannotRunModules(_, failedChecks)) =>
          failedChecks.map(_.module) shouldBe Seq(ModuleName("core.test"))
        }
      }
    }

    "modules cannot run, and the checks of others fail" should {
      "list the reasons, and the failed checks, each sorted by module name" in {
        val build = new StubBuild(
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
        val testCommand = new TestCommandUnderTest(new StubBuild(modules, checkFailures = checkFailures))
        testCommand.execute("alpha.test", "-oHw")
        testCommand.stdoutUnderModule("alpha.test") shouldBe Seq("  *** MODULE ABORTED ***", "    alpha.test cannot resolve")
      }

      "still run the other modules" in {
        val testCommand = new TestCommandUnderTest(new StubBuild(modules, checkFailures = checkFailures))
        testCommand.execute("alpha.test", "-oHw")
        testCommand.stdoutUnderModule("beta.test") shouldBe Seq("  [stdout] beta.test ran")
      }
    }

    "one module's run fails" should {
      "attach the run's failure to that module only" in {
        val testCommand = new TestCommandUnderTest(
          new StubBuild(Seq(jvmModule("alpha.test"), jvmModule("beta.test")), runFailures = Map(ModuleName("alpha.test") -> "alpha.test does not compile"))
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
      val newBuild = () => new StubBuild(Seq(jvmModule("alpha.test")), runFailures = Map(ModuleName("alpha.test") -> "alpha.test does not compile"))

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
        new TestCommandUnderTest(new StubBuild(Seq(jvmModule("alpha.test")))).execute("alpha.test", "-fJ", "report.json") shouldBe Right(())
      }
    }
  }
}
