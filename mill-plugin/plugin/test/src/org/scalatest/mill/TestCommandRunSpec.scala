package org.scalatest.mill

import java.nio.file.Path
import java.time.Instant
import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ConsolidationState
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.mutable

final class TestCommandRunSpec extends AnyWordSpec with should.Matchers {

  private val workspaceRoot: Path = Path.of("workspace").toAbsolutePath

  private val modulesFolder: Path = workspaceRoot.resolve("out").resolve("modules")

  private def jvmModule(name: String): SelectedModule[Unit] = SelectedModule((), ModuleName(name), isJvm = true)

  private def scalaJsModule(name: String): SelectedModule[Unit] = SelectedModule((), ModuleName(name), isJvm = false)

  private val runnableCheck: ModuleCheck = ModuleCheck(Nil, Set(ResolvedDependency.forkCoreOfThisRelease))

  private val checkWithoutThisRelease: ModuleCheck = ModuleCheck(Nil, Set.empty)

  private final class StubBuild(
      modules: Seq[SelectedModule[Unit]],
      checkFailures: Map[String, String] = Map.empty,
      checks: Map[String, ModuleCheck] = Map.empty,
      runFailures: Map[String, String] = Map.empty,
      steps: mutable.Buffer[String] = mutable.Buffer.empty
  ) extends TestCommandBuild[Unit] {

    private val checkedModules = mutable.Buffer.empty[ModuleName]
    private val ranModules = mutable.Buffer.empty[RunnableModule[Unit]]
    private val consolidationsRun = mutable.Buffer.empty[(Consolidation, ConsolidationState)]

    def checked: Seq[ModuleName] = checkedModules.toSeq

    def ran: Seq[RunnableModule[Unit]] = ranModules.toSeq

    /** The consolidation the modules ran with, and its state while they ran. */
    def consolidationRun: (Consolidation, ConsolidationState) = consolidationsRun.head

    def select(moduleSelectors: Seq[ModuleSelectorArgument]): Either[TestCommandFailure, SelectedModules[Unit]] = {
      steps += "select the modules"
      Right(SelectedModules(modules, Vector.empty))
    }

    def check(modules: Seq[SelectedModule[Unit]]): SelectedModule[Unit] => Either[String, ModuleCheck] = {
      modules.foreach(module => steps += s"check ${module.name.value}")
      checkedModules ++= modules.map(_.name)
      module => checkFailures.get(module.name.value).toLeft(checks.getOrElse(module.name.value, runnableCheck))
    }

    def run(modules: Seq[RunnableModule[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): RunnableModule[Unit] => Option[String] = {
      modules.foreach(module => steps += s"run ${module.name.value}")
      ranModules ++= modules
      consolidationsRun += consolidation -> consolidation.state
      module => runFailures.get(module.name.value)
    }

    def allowingWritesAnywhere[A](write: => A): A = write
  }

  private final class StepRecordingTargets(steps: mutable.Buffer[String]) {

    val at: (Path, OutputLetter) => ConsolidatedOutputTarget = (path, _) =>
      new ConsolidatedOutputTarget {

        def delete(): Either[TestCommandFailure, Unit] = {
          steps += s"delete ${path.getFileName}"
          Right(())
        }

        def write(writeOutput: (String => Unit) => Unit): Either[OutputFileNotWritten, Unit] = {
          writeOutput(_ => ())
          steps += s"write ${path.getFileName}"
          Right(())
        }
      }
  }

  private final class TestCommandUnderTest(
      build: TestCommandBuild[Unit],
      outputTargetAt: (Path, OutputLetter) => ConsolidatedOutputTarget = new RecordingOutputTargets().at,
      clearedModuleFolder: ModuleName => Path = module => modulesFolder.resolve(module.value)
  ) {

    private val stdoutLines = mutable.Buffer.empty[String]

    def execute(arguments: String*): Either[TestCommandFailure, Unit] =
      new TestCommandRun(build, workspaceRoot, outputTargetAt, clearedModuleFolder, line => stdoutLines += line, BuildTool("Mill", "1.3.1"), "\n", () => Instant.EPOCH)
        .execute(arguments)

    /** The human-readable output written to stdout, without colour, given `-oHw`, without its summary line. */
    def stdoutWithoutSummaryLine: Seq[String] = stdoutLines.toSeq.dropRight(1)
  }

  "A test command run" when {
    "its arguments do not parse" should {
      "fail on them before taking any other step" in {
        val steps = mutable.Buffer.empty[String]
        val result = new TestCommandUnderTest(new StubBuild(Seq(jvmModule("core.test")), steps = steps), new StepRecordingTargets(steps).at)
          .execute("core.test", "-fJ")
        result shouldBe Left(TestCommandFailure.OutputPathMissing("-fJ"))
        steps shouldBe empty
      }
    }

    "every selected module can run" should {
      "delete the output files, select the modules, check them, clear their folders, run them and write the outputs, in that order" in {
        val steps = mutable.Buffer.empty[String]
        new TestCommandUnderTest(
          new StubBuild(Seq(jvmModule("core.test")), steps = steps),
          new StepRecordingTargets(steps).at,
          module => {
            steps += s"clear ${module.value}"
            modulesFolder.resolve(module.value)
          }
        ).execute("core.test", "-fJ", "report.json")
        steps shouldBe Seq("delete report.json", "select the modules", "check core.test", "clear core.test", "run core.test", "write report.json")
      }

      "end the consolidation once the modules have run" in {
        val build = new StubBuild(Seq(jvmModule("core.test")))
        new TestCommandUnderTest(build).execute("core.test")
        val (consolidation, stateWhileModulesRan) = build.consolidationRun
        (stateWhileModulesRan, consolidation.state) shouldBe ((ConsolidationState.Open, ConsolidationState.Ended))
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
        val build = new StubBuild(modules)
        new TestCommandUnderTest(build).execute("core.test")
        build.checked shouldBe Seq(ModuleName("core.test"))
      }
    }

    "modules cannot run, and the checks of others fail" should {
      "list the reasons, and the failed checks, each by module name" in {
        val build = new StubBuild(
          Seq(scalaJsModule("js.test"), jvmModule("core.test"), jvmModule("util.test"), jvmModule("app.test")),
          checkFailures = Map("util.test" -> "util.test cannot resolve", "app.test" -> "app.test cannot resolve"),
          checks = Map("core.test" -> checkWithoutThisRelease)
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
      val checkFailures = Map("alpha.test" -> "alpha.test cannot resolve")

      "attach the check's failure to that module" in {
        val testCommand = new TestCommandUnderTest(new StubBuild(modules, checkFailures = checkFailures))
        testCommand.execute("alpha.test", "-oHw")
        testCommand.stdoutWithoutSummaryLine shouldBe Seq("[alpha.test]", "  *** MODULE ABORTED ***", "    alpha.test cannot resolve")
      }

      "still run the other modules" in {
        val build = new StubBuild(modules, checkFailures = checkFailures)
        new TestCommandUnderTest(build).execute("alpha.test")
        build.ran.map(_.name) shouldBe Seq(ModuleName("beta.test"))
      }
    }

    "one module's run fails" should {
      "attach the run's failure to that module only" in {
        val testCommand = new TestCommandUnderTest(
          new StubBuild(Seq(jvmModule("alpha.test"), jvmModule("beta.test")), runFailures = Map("alpha.test" -> "alpha.test does not compile"))
        )
        testCommand.execute("alpha.test", "-oHw")
        testCommand.stdoutWithoutSummaryLine shouldBe Seq("[alpha.test]", "  *** MODULE ABORTED ***", "    alpha.test does not compile")
      }
    }

    "a module fails" should {
      val build = () => new StubBuild(Seq(jvmModule("alpha.test")), runFailures = Map("alpha.test" -> "alpha.test does not compile"))

      "fail naming the module, where the outputs are written" in {
        new TestCommandUnderTest(build()).execute("alpha.test", "-fJ", "report.json") shouldBe
          Left(TestCommandFailure.ModulesFailed(Seq(ModuleName("alpha.test"))))
      }

      "fail on the outputs, where they cannot be written" in {
        val unwritable = new RecordingOutputTargets(unwritable = Set(workspaceRoot.resolve("report.json")))
        new TestCommandUnderTest(build(), unwritable.at).execute("alpha.test", "-fJ", "report.json") should matchPattern {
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
