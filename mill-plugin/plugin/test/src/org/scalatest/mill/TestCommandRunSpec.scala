package org.scalatest.mill

import java.nio.charset.StandardCharsets
import java.nio.file.Path
import org.scalatest.Inside
import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.mill.RecordingTestCommandBuild.jvmModule
import org.scalatest.mill.RecordingTestCommandBuild.scalaJsModule
import org.scalatest.wordspec.AnyWordSpec
import scala.util.control.NonFatal

final class TestCommandRunSpec extends AnyWordSpec with should.Matchers with Inside {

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

  private def executeWhileCoreTestRuns(
      thrown: Option[Throwable],
      lateModule: Option[ModuleName] = None
  ): (Either[TestCommandFailure, Unit], JsonOutputRoot) = {
    val world = TestCommandWorld.withSuites("core.test" -> Seq(SampleSuite.stackSuiteHoldingOnly("pushes")), "api.test" -> Seq(SampleSuite.calculatorSuite))
    val invocation = new TestCommandInvocation(world, Seq("core.test", "api.test"), "report.json")
    lateModule match {
      case Some(module) => invocation.enterAfterTheFailure(module)
      case None => invocation.holdTestsStarted(ModuleName("core.test"))
    }
    thrown.foreach(invocation.throwFromTheEvaluation)
    (invocation.run(), world.outputFiles.jsonRoot("report.json"))
  }

  /**
   * A build that holds only core.test. It calls `enter` on each `ModuleRun` with `body` and catches what that rethrows,
   * as Mill catches a task's exception. It gives `failure` as every module's failure.
   */
  private final class BuildEnteringEachModuleRun(body: () => Unit, failure: Option[String])
      extends ForwardingTestCommandBuild(new RecordingTestCommandBuild(Seq(jvmModule("core.test")))) {

    override def run(moduleRuns: Seq[ModuleRun[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): ModuleRun[Unit] => Option[String] = {
      moduleRuns.foreach { moduleRun =>
        try {
          moduleRun.enter(body())
        } catch {
          case NonFatal(_) => ()
        }
      }
      _ => failure
    }
  }

  private def jsonOutputOf(build: TestCommandBuild[Unit], modules: String*): JsonOutputRoot =
    jsonOutputOver(outputTargets => new TestCommandUnderTest(build, outputTargets.at), modules*)

  private def jsonOutputOver(testCommandWritingTo: RecordingOutputTargets => TestCommandUnderTest, modules: String*): JsonOutputRoot = {
    val outputTargets = new RecordingOutputTargets
    testCommandWritingTo(outputTargets).execute(modules ++ Seq("-fJ", "report.json")*)
    JsonOutputRoot.read(outputTargets.written(TestCommandUnderTest.workspaceRoot.resolve("report.json")))
  }

  /** The capture of one run of the test command, over a recording console. */
  private final class CaptureOfOneRun {

    val console: RecordingTaskOutputConsole = new RecordingTaskOutputConsole

    val capture: TaskOutputCapture = new TaskOutputCapture(console)

    def nestedTaskOfModuleWrites(module: String, line: String): Unit = TaskOutputWorld.nestedTaskWritesInOneWriteTo(capture, OutputNode.Module(ModuleName(module)), Seq(line))

    def testCommandWrites(line: String): Unit = TaskOutputWorld.testCommandWritesTo(capture, line)

    private val ownStdout: TestCommandStream = new TestCommandStream(LineStream.Stdout, TaskOutputWorld.lineText, capture)

    /** The test command writes `text` to its own stdout, which passes on each line once it is whole. */
    def testCommandPrints(text: String): Unit = ownStdout.write(text.getBytes(StandardCharsets.UTF_8))

    def testCommandOver(
        build: TestCommandBuild[Unit],
        outputTargets: RecordingOutputTargets = new RecordingOutputTargets,
        writeStdout: String => Unit = _ => ()
    ): TestCommandUnderTest =
      new TestCommandUnderTest(build, outputTargets.at, writeStdout = writeStdout, newCapture = () => capture, passPartialLines = () => ownStdout.passPartialLine())

    def jsonOutputOf(build: TestCommandBuild[Unit], module: String): JsonOutputRoot = jsonOutputOver(testCommandOver(build, _), module)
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
        build.askedToRun.map(module => module.name -> module.folder) shouldBe Seq(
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
        val build = new RecordingTestCommandBuild(Seq(jvmModule("alpha.test")), upstreamFailures = Map(ModuleName("alpha.test") -> "alpha.test does not compile"))
        inside(new TestCommandUnderTest(build).execute("alpha.test", "-fJ", "report.json")) { case Left(TestCommandFailure.NodesFailed(_, modules)) =>
          modules shouldBe Seq(ModuleName("alpha.test"))
        }
      }
    }

    "reading a module's failure from the build's results throws" should {
      def buildWhoseFailureReadThrows: TestCommandBuild[Unit] =
        ThrowingTestCommandBuild.failureReadThrowing(
          new RecordingTestCommandBuild(Seq(jvmModule("core.test"))),
          modulesWhoseTestsEnd = Set.empty,
          module = ModuleName("core.test"),
          thrown = new IllegalStateException("results lost")
        )

      "attach what it threw to the root" in {
        jsonOutputOf(buildWhoseFailureReadThrows, "core.test").failureMessages shouldBe Seq("results lost")
      }

      "give the module, whose tests never started, a failure saying that its tests did not run" in {
        jsonOutputOf(buildWhoseFailureReadThrows, "core.test").moduleNode(ModuleName("core.test")).failureMessages shouldBe Seq(TestCommandRun.testsDidNotRunFailure)
      }

      "fail naming the root" in {
        inside(new TestCommandUnderTest(buildWhoseFailureReadThrows).execute("core.test")) { case Left(TestCommandFailure.NodesFailed(rootFailed, _)) =>
          rootFailed shouldBe true
        }
      }
    }

    "reading one module's failure throws, and the tests of the others never started" should {
      def buildWhoseFailureReadThrowsForBeta(upstreamFailures: Map[ModuleName, String]): TestCommandBuild[Unit] =
        ThrowingTestCommandBuild.failureReadThrowing(
          new RecordingTestCommandBuild(Seq(jvmModule("alpha.test"), jvmModule("beta.test")), upstreamFailures = upstreamFailures),
          modulesWhoseTestsEnd = Set.empty,
          module = ModuleName("beta.test"),
          thrown = new IllegalStateException("results lost")
        )

      "give a module read before it, which has no failure of its own, a failure saying that its tests did not run" in {
        val json = jsonOutputOf(buildWhoseFailureReadThrowsForBeta(Map.empty), "alpha.test", "beta.test")
        json.moduleNode(ModuleName("alpha.test")).failureMessages shouldBe Seq(TestCommandRun.testsDidNotRunFailure)
      }

      "give a module that has a failure of its own only that failure" in {
        val json = jsonOutputOf(buildWhoseFailureReadThrowsForBeta(Map(ModuleName("alpha.test") -> "alpha.test does not compile")), "alpha.test", "beta.test")
        json.moduleNode(ModuleName("alpha.test")).failureMessages shouldBe Seq("alpha.test does not compile")
      }
    }

    "a module's tests are still running when the build's run returns" should {
      "fail naming the root" in {
        val (result, _) = executeWhileCoreTestRuns(thrown = None)
        inside(result) { case Left(TestCommandFailure.NodesFailed(rootFailed, _)) =>
          rootFailed shouldBe true
        }
      }

      "give a module whose tests never started a failure saying that its tests did not run" in {
        val (_, json) = executeWhileCoreTestRuns(thrown = None)
        json.moduleNode(ModuleName("api.test")).failureMessages shouldBe Seq(TestCommandRun.testsDidNotRunFailure)
      }

      "refuse a module run entered after the build's run returns" in {
        val (_, json) = executeWhileCoreTestRuns(thrown = None, lateModule = Some(ModuleName("api.test")))
        json.runsOf(ModuleName("api.test")) shouldBe empty
      }
    }

    "the build's run throws while a module's tests are still running" should {
      "attach only what the run threw to the root" in {
        val (_, json) = executeWhileCoreTestRuns(thrown = Some(new IllegalStateException("evaluator lost")))
        json.failureMessages shouldBe Seq("evaluator lost")
      }
    }

    "a module's tests throw" should {
      "give what they threw as the module's failure" in {
        val build = new BuildEnteringEachModuleRun(() => throw new IllegalStateException("core.test's tests broke"), failure = None)
        jsonOutputOf(build, "core.test").moduleNode(ModuleName("core.test")).failureMessages shouldBe Seq("core.test's tests broke")
      }
    }

    "the build's run starts no module's tests and gives no failure for them, and no root failure occurs" should {
      "succeed, giving no module a failure" in {
        val build = new ForwardingTestCommandBuild(new RecordingTestCommandBuild(Seq(jvmModule("core.test")))) {
          override def run(moduleRuns: Seq[ModuleRun[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): ModuleRun[Unit] => Option[String] =
            _ => None
        }
        new TestCommandUnderTest(build).execute("core.test") shouldBe Right(())
      }
    }

    "a module's tests ran but the build reports a failure for it" should {
      "ignore the build's failure" in {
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

  "A test command run's capture of its tasks' output" when {
    "the check writes a line, and every selected module can run" should {
      "capture the line against the module once the consolidation starts" in {
        val run = new CaptureOfOneRun
        val build = new RecordingTestCommandBuild(Seq(jvmModule("core.test"))).withCheckFirstDoing(run.nestedTaskOfModuleWrites("core.test", "resolving core.test"))
        run.jsonOutputOf(build, "core.test").capturedLinesOf(ModuleName("core.test")).map(TaskOutputWorld.textOf) should contain("resolving core.test")
      }
    }

    "the check writes a line, and a selected module cannot run" should {
      "show the line on the console" in {
        val run = new CaptureOfOneRun
        val build = new RecordingTestCommandBuild(Seq(scalaJsModule("js.test"), jvmModule("core.test")))
          .withCheckFirstDoing(run.nestedTaskOfModuleWrites("core.test", "resolving core.test"))
        run.testCommandOver(build).execute("js.test", "core.test")
        run.console.lines shouldBe Seq("resolving core.test")
      }
    }

    "the check writes a line, then throws" should {
      "show the line on the console and let what the check threw escape" in {
        val run = new CaptureOfOneRun
        val build = new RecordingTestCommandBuild(Seq(jvmModule("core.test"))).withCheckFirstDoing {
          run.nestedTaskOfModuleWrites("core.test", "resolving core.test")
          throw new IllegalStateException("the check broke")
        }
        the[IllegalStateException] thrownBy run.testCommandOver(build).execute("core.test") should have message "the check broke"
        run.console.lines shouldBe Seq("resolving core.test")
      }
    }

    "the test command writes a line while a module's tests run" should {
      "capture the line against the root, as the consolidation started before the tests" in {
        val run = new CaptureOfOneRun
        val build = new RecordingTestCommandBuild(Seq(jvmModule("core.test"))).withTestsFirstDoing(ModuleName("core.test"))(
          run.testCommandWrites("starting 2 test workers")
        )
        run.jsonOutputOf(build, "core.test").capturedLines.map(TaskOutputWorld.textOf) shouldBe Seq("starting 2 test workers")
      }
    }

    "the test command writes a line as it writes the consolidated output" should {
      "show the line on the console, as the consolidation has ended" in {
        val run = new CaptureOfOneRun
        run.testCommandOver(new RecordingTestCommandBuild(Seq(jvmModule("core.test"))), writeStdout = _ => run.testCommandWrites("closing 2 test workers"))
          .execute("core.test")
        run.console.lines should contain("closing 2 test workers")
      }

      "show the line on the console after a root failure" in {
        val run = new CaptureOfOneRun
        val build = ThrowingTestCommandBuild.evaluationThrowing(
          new RecordingTestCommandBuild(Seq(jvmModule("core.test"))),
          modulesWhoseTestsEnd = Set.empty,
          thrown = new IllegalStateException("evaluator lost")
        )
        run.testCommandOver(build, writeStdout = _ => run.testCommandWrites("closing 2 test workers")).execute("core.test")
        run.console.lines should contain("closing 2 test workers")
      }
    }

    "the test command's own line is unfinished when the consolidation starts" should {
      "show the part written before the start on the console" in {
        val run = new CaptureOfOneRun
        run.testCommandOver(new RecordingTestCommandBuild(Seq(jvmModule("core.test"))).withCheckFirstDoing(run.testCommandPrints("resolving ")))
          .execute("core.test")
        run.console.lines shouldBe Seq("resolving ")
      }
      "capture the rest of the line against the root as a line of its own" in {
        val run = new CaptureOfOneRun
        val build = new RecordingTestCommandBuild(Seq(jvmModule("core.test")))
          .withCheckFirstDoing(run.testCommandPrints("resolving "))
          .withTestsFirstDoing(ModuleName("core.test"))(run.testCommandPrints("core.test\n"))
        run.jsonOutputOf(build, "core.test").capturedLines shouldBe Seq(CapturedLine.Stdout("core.test\n"))
      }
    }

    "the test command's own line is unfinished when the consolidation ends" should {
      "capture the part written before the end against the root, with no line ending" in {
        val run = new CaptureOfOneRun
        val build = new RecordingTestCommandBuild(Seq(jvmModule("core.test"))).withTestsFirstDoing(ModuleName("core.test"))(run.testCommandPrints("waiting"))
        run.jsonOutputOf(build, "core.test").capturedLines shouldBe Seq(CapturedLine.Stdout("waiting"))
      }
      "show the rest of the line on the console" in {
        val run = new CaptureOfOneRun
        val build = new RecordingTestCommandBuild(Seq(jvmModule("core.test"))).withTestsFirstDoing(ModuleName("core.test"))(run.testCommandPrints("waiting"))
        run.testCommandOver(build).execute("core.test")
        run.testCommandPrints(" for 2 test workers\n")
        run.console.lines shouldBe Seq(" for 2 test workers")
      }
    }

    "the build's run throws after the test command's own line is left unfinished while the consolidation is open" should {
      "not pass that part of the line on" in {
        val run = new CaptureOfOneRun
        val build = ThrowingTestCommandBuild.evaluationThrowing(
          new RecordingTestCommandBuild(Seq(jvmModule("core.test"))).withTestsFirstDoing(ModuleName("core.test"))(run.testCommandPrints("waiting")),
          modulesWhoseTestsEnd = Set(ModuleName("core.test")),
          thrown = new InterruptedException("evaluation interrupted")
        )
        an[InterruptedException] should be thrownBy run.testCommandOver(build).execute("core.test")
        run.console.written shouldBe empty
      }
    }

    "the build's run throws an exception that is not a root failure after the consolidation starts" should {
      def buildInterrupted: TestCommandBuild[Unit] =
        ThrowingTestCommandBuild.evaluationThrowing(
          new RecordingTestCommandBuild(Seq(jvmModule("core.test"))),
          modulesWhoseTestsEnd = Set.empty,
          thrown = new InterruptedException("evaluation interrupted")
        )

      "let what the run threw escape" in {
        val run = new CaptureOfOneRun
        the[InterruptedException] thrownBy run.testCommandOver(buildInterrupted).execute("core.test") should have message "evaluation interrupted"
      }

      "show a line written afterwards on the console" in {
        val run = new CaptureOfOneRun
        an[InterruptedException] should be thrownBy run.testCommandOver(buildInterrupted).execute("core.test")
        run.testCommandWrites("closing 2 test workers")
        run.console.lines shouldBe Seq("closing 2 test workers")
      }
    }
  }

  "The root failure for a module whose tests are still running" should {
    "say that the module's tests were still running when Mill's evaluation returned" in {
      TestCommandRun.stillRunningFailure(ModuleName("core.test")) shouldBe
        "the tests of core.test were still running when Mill's evaluation of the selected modules' tests returned"
    }
  }
}
