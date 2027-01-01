package org.scalatest.mill.command

import java.nio.charset.StandardCharsets
import java.time.Instant
import mill.api.Discover
import mill.api.Logger
import mill.api.Result
import mill.api.Task
import mill.api.Task.Simple as T
import mill.javalib.Dep
import mill.javalib.api.CompilationResult
import mill.util.TokenReaders.*
import org.scalatest.arguments.Arguments
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunnerArgument
import org.scalatest.consolidation.testresults.state.BuildTool
import org.scalatest.events.TestClassName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.ConsolidatedTest
import org.scalatest.mill.InMemoryBuild
import org.scalatest.mill.InMemoryTestClass
import org.scalatest.mill.InMemoryTestModule
import org.scalatest.mill.JsonOutputRoot
import org.scalatest.mill.OpensMillsConsoles
import org.scalatest.mill.SampleBuild
import org.scalatest.mill.SampleModule
import org.scalatest.mill.SampleSuite
import org.scalatest.mill.SampleTest
import org.scalatest.mill.SampleTestName
import org.scalatest.mill.Scalatest
import org.scalatest.mill.SteppedTickScheduler
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.Terminal
import org.scalatest.mill.arguments.ConsoleOutputArgument
import org.scalatest.mill.arguments.ConsolidationArguments
import org.scalatest.mill.arguments.ConsolidationReporterArgument
import org.scalatest.mill.arguments.ModuleSelectorArgument
import org.scalatest.mill.evaluation.EvaluatedTasks
import org.scalatest.mill.evaluation.MillTaskEvaluator
import org.scalatest.mill.evaluation.TaskEvaluator
import org.scalatest.mill.modules.MillModuleResolver
import org.scalatest.mill.modules.SelectedModule
import org.scalatest.mill.output.ProgressOutput
import org.scalatest.mill.output.files.FileWriter
import scala.concurrent.duration.DurationInt
import scala.util.Try

final class ScalatestCommandSpec extends AnyFreeSpec with should.Matchers with OpensMillsConsoles {

  "scalatest/test" - {
    "if the tests of one of two modules fail" - {
      "fails, and writes both modules to stdout and to a JSON file" in {
        SampleBuild.within(new BuildWhoseCoreTestsFail(_)) { build =>
          val run = build.scalatestTest("__.test", "-oHw", "-fJ", "report.json")

          run.result shouldBe Left("scalatest/test: The tests of core.test failed")
          run.stdout.linesIterator.toSeq shouldBe Seq(
            "[app.test]",
            "  Run 1:",
            "    StackSuite:",
            "      - pushes",
            "    [stdout] pushing",
            "[core.test]",
            "  QueueSuite:",
            "    - polls *** FAILED ***",
            "      the queue was empty (QueueSuite.scala:1)",
            "Suites: 2/2: 1 succeeded, 1 failed. Tests: 2/2: 1 succeeded, 1 failed"
          )
          val report = reportOf(build)
          report.moduleNodeNames shouldBe Seq("app.test", "core.test")
          Seq("pushes", "polls").map(report.testNode(_).outcome) shouldBe Seq(Some("succeeded"), Some("failed"))
        }
      }
    }

    "if a selected module is not a test module of this release" - {
      "fails before any test starts, naming that module, and writes no consolidated output" in {
        SampleBuild.within(new BuildWhoseCoreTestsDoNotUseThisRelease(_)) { build =>
          val run = build.scalatestTest("__.test", "-oH", "-fJ", "report.json")

          run.result.left.getOrElse("") should include("core.test must depend on com.edc::scalatest::")
          build.testsRun shouldBe empty
          (run.stdout, os.exists(build.workspace / "report.json")) shouldBe (("", false))
        }
      }
    }

    "if a task that a module's tests depend on throws" - {
      "fails that module with what the task threw, and runs the other module's tests" in {
        SampleBuild.within(new BuildWhoseCoreTestsCompileThrows(_, new IllegalStateException("the disk is full"))) { build =>
          val run = build.scalatestTest("app.test", "core.test", "-fJ", "report.json")

          run.result shouldBe Left("scalatest/test: The tests of core.test failed")
          build.testsRun shouldBe Set(SampleTestName("StackSuite", "pushes"))
          reportOf(build).moduleNode(ModuleName("core.test")).failureMessages shouldBe
            Seq("core.test.compile the disk is full")
        }
      }
    }

    "if a module's tests do not compile" - {
      for (
        (haltSetting, command) <- Seq(
          "with `--halt-on-failure` on its command line" -> Seq("scalatest/test", "--halt-on-failure", "app.test", "core.test"),
          "with `.haltOnFailure` in the `ConsolidatedTest` module that runs it" -> Seq("integrationTests")
        )
      ) {
        s"does not start the tests of the next module, $haltSetting" in {
          SampleBuild.within(new BuildWhoseAppTestsDoNotCompile(_)) { build =>
            // Mill itself continues after a failure here, so only `scalatest/test` can stop the tests of `core.test` from starting.
            build.run(command, keepGoing = true, threads = 1)

            if (!build.appTestsCompileHasRun) fail("app.test.compile did not run")
            build.testsRun shouldBe empty
          }
        }
      }
    }

    "if Mill's evaluation of the modules' checks throws" - {
      "fails the root with the error that the evaluation threw, fails each module because its tests did not run, and writes the consolidated output" in {
        SampleBuild.within(new BuildWhoseCoreTestsCheckThrows(_, new OutOfMemoryError("Java heap space"))) { build =>
          val run = build.scalatestTest("app.test", "core.test", "-fJ", "report.json")

          run.result shouldBe Left("scalatest/test: The root and the tests of app.test and core.test failed")
          build.testsRun shouldBe empty
          val report = reportOf(build)
          report.failureMessages.mkString should include("java.lang.OutOfMemoryError: Java heap space")
          Seq("app.test", "core.test").map(module => report.moduleNode(ModuleName(module)).failureMessages) shouldBe
            Seq.fill(2)(Seq("the tests did not run, because of a failure attached to the root"))
        }
      }
    }

    "if Mill's evaluation of the modules' tests throws" - {
      "drops a line that a task writes afterwards, without throwing" in {
        SampleBuild.within(new BuildWhoseCoreTestsCompileThrows(_, new OutOfMemoryError("Java heap space"))) { build =>
          build.withEvaluator() { evaluator =>
            val console = openConsole()
            val command = new ScalatestCommand(
              buildTool = BuildTool("Mill", "1.3.1"),
              createModuleResolver = settings => MillModuleResolver.from(evaluator, new SelectedModule.Impl(_, settings)),
              taskEvaluator = new MillTaskEvaluator(evaluator),
              now = () => Instant.now(),
              log = console.log,
              charset = StandardCharsets.UTF_8,
              workspaceRoot = build.workspace,
              moduleTestOutputRoot = os.temp.dir(dir = build.workspace, deleteOnExit = false),
              tickScheduler = new SteppedTickScheduler,
              openFile = FileWriter.openNew
            )
            val modules = Seq("app.test", "core.test").map(ModuleSelectorArgument(_))
            Try(command.run(ConsolidationArguments(moduleSelectorArguments = modules), Arguments.Parsed()))

            val logOfAppTestsCompile = build.logOfAppTestsCompile.getOrElse(fail("app.test.compile did not run"))
            noException should be thrownBy logOfAppTestsCompile.info("closing 2 test workers")
            console.lines should not contain "closing 2 test workers"
          }
        }
      }
    }

    "if a progress file can no longer be written and no test in any module matches" - {
      "fails because no tests matched, without naming the file, and deletes the file" in {
        val progressFile = os.sub / "progress.txt"
        val ledger = InMemoryTestClass(TestClassName("core.LedgerSpec"), tests = Nil)
        InMemoryBuild.within(InMemoryTestModule(ModuleName("core.test"), forkGroups = Seq(Seq(ledger)))) { build =>
          build.startScalatestTest("core.test", "-fP", progressFile.toString, "--", "-n", "samples.Slow")
          build.runChecks()
          build.startFirstTestClass(ModuleName("core.test"))
          build.breakFile(progressFile)
          build.advance(ProgressOutput.shortestGap)

          build.finish().result shouldBe Left("scalatest/test: no tests matched -n samples.Slow in any selected module")
          build.hasWritten(progressFile) shouldBe false
        }
      }
    }

    "if an error stops progress output while the tests run" - {
      "writes the human-readable output and the JSON output, and then throws the error" in {
        InMemoryBuild.within(InMemoryTestModule.withOneTestClass(ModuleName("core.test"), TestClassName("core.LedgerSpec"))) { build =>
          build.startScalatestTest("core.test", "-oHPw", "-fJ", "report.json")
          build.runChecks()
          build.tickScheduler.throwOnNextRead(new LinkageError("no such method"))
          build.advance(ProgressOutput.shortestGap)

          the[LinkageError] thrownBy build.finish() should have message "no such method"
          build.stdoutLines.last shouldBe "Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded"
          build.hasWritten(os.sub / "report.json") shouldBe true
        }
      }
    }

    "if an error escapes while a file gains its human-readable output" - {
      "deletes the file, which already has progress" in {
        val bothOutputs = os.sub / "both.txt"
        InMemoryBuild.within(InMemoryTestModule.withOneTestClass(ModuleName("core.test"), TestClassName("core.LedgerSpec"))) { build =>
          build.startScalatestTest("core.test", "-fHPw", bothOutputs.toString)
          build.runChecks()
          if (build.linesOf(bothOutputs).isEmpty) fail("no progress was written to both.txt")
          build.breakFile(bothOutputs, new OutOfMemoryError("Java heap space"))

          an[OutOfMemoryError] should be thrownBy build.finish()
          build.hasWritten(bothOutputs) shouldBe false
        }
      }
    }

    "if an error escapes while progress output is running" - {
      "stops progress output, and removes the progress line" in {
        TemporaryFolder.within("scalatest-command-") { workspace =>
          val console = openConsole(Terminal.live)
          val tickScheduler = new SteppedTickScheduler
          val command = new ScalatestCommand(
            buildTool = BuildTool("Mill", "1.3.1"),
            createModuleResolver = _ => _ => Right(Nil),
            taskEvaluator = new ThrowingTaskEvaluator(new LinkageError("no such method")),
            now = () => Instant.EPOCH,
            log = console.log,
            charset = StandardCharsets.UTF_8,
            workspaceRoot = workspace,
            moduleTestOutputRoot = workspace,
            tickScheduler = tickScheduler,
            openFile = FileWriter.openNew
          )
          val arguments = ConsolidationArguments(
            consoleOutputArgument = Some(ConsoleOutputArgument(ConsolidationReporterArgument.Progress(Set.empty))),
            moduleSelectorArguments = Seq(ModuleSelectorArgument("core.test"))
          )

          a[LinkageError] should be thrownBy console.whileScalatestTestRuns(command.run(arguments, Arguments.Parsed()))
          tickScheduler.isTicking shouldBe false
          console.advance(1.second)
          console.promptLines.mkString should not include "Discovering Suites to run..."
        }
      }
    }

    "if a module has its own ScalaTest arguments" - {
      "gives its test worker both those and the command's" in {
        SampleBuild.within(new BuildWhoseAppTestsLeaveOutSlowTests(_)) { build =>
          build.scalatestTest("app.test", "--", "-Dstage=ci").result shouldBe Right(())

          build.testArgumentsOfWorkers("app.test") shouldBe Seq(Seq("-Dstage=ci", "-l", "samples.Slow"))
        }
      }
    }

    "if one module's test worker takes its classes from a queue, and another's receives them all at once" - {
      "tells both workers to halt on failure, with `--halt-on-failure`" in {
        argumentsOfEachWorkerAfterEventLog("--halt-on-failure") shouldBe Seq.fill(2)(Seq(RunnerArgument.forHaltOnFailure))
      }

      "does not tell either worker to halt on failure, without `--halt-on-failure`" in {
        argumentsOfEachWorkerAfterEventLog() shouldBe Seq.fill(2)(Seq(Nil))
      }
    }
  }

  private def argumentsOfEachWorkerAfterEventLog(arguments: String*): Seq[Seq[Seq[String]]] =
    SampleBuild.within(new BuildWhoseCoreTestsRunAsABatch(_)) { build =>
      build.scalatestTest(Seq("app.test", "core.test") ++ arguments*).result shouldBe Right(())
      Seq("app.test", "core.test").map(build.argumentsOfWorkersAfterEventLog)
    }

  private def reportOf(build: SampleBuild): JsonOutputRoot = JsonOutputRoot.read(os.read(build.workspace / "report.json"))
}

private final class ThrowingTaskEvaluator(error: Throwable) extends TaskEvaluator {
  def evaluate[T](tasks: Seq[Task[T]], logger: Logger, onTaskFailure: Option[() => Unit]): Either[Throwable, EvaluatedTasks[Task[?]]] = throw error
}

private val stackSuite: SampleSuite = SampleSuite("StackSuite", Seq(SampleTest("pushes", stdoutLines = Seq("pushing"))))

private final class BuildWhoseCoreTestsFail(workspace: os.Path) extends SampleBuild(workspace) {

  object app extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] =
        Seq(stackSuite.copy(tests = stackSuite.tests.map(_.copy(heldUntilRun = Some(SampleTestName("QueueSuite", "polls"))))))
    }
  }

  object core extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = Seq(SampleSuite("QueueSuite", Seq(SampleTest("polls", failureMessage = Some("the queue was empty")))))
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}

private final class BuildWhoseCoreTestsDoNotUseThisRelease(workspace: os.Path) extends SampleBuild(workspace) {

  object app extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = Seq(stackSuite)
    }
  }

  object core extends SampleModule {
    object test extends SampleTests {
      override def mvnDeps: T[Seq[Dep]] = Task { Seq.empty[Dep] }
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}

private final class BuildWhoseCoreTestsCheckThrows(workspace: os.Path, thrown: Throwable) extends SampleBuild(workspace) {

  object app extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = Seq(stackSuite)
    }
  }

  object core extends SampleModule {
    object test extends SampleTests {
      override def testArgsDefault: T[Seq[String]] = Task { throw thrown }
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}

private final class BuildWhoseCoreTestsCompileThrows(workspace: os.Path, thrown: Throwable) extends SampleBuild(workspace) {

  @volatile var logOfAppTestsCompile: Option[Logger] = None

  object app extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = Seq(stackSuite)
      override def compile: T[CompilationResult] = Task {
        logOfAppTestsCompile = Some(Task.log)
        super.compile()
      }
    }
  }

  object core extends SampleModule {
    object test extends SampleTests {
      override def compile: T[CompilationResult] = Task { throw thrown }
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}

private final class BuildWhoseAppTestsDoNotCompile(workspace: os.Path) extends SampleBuild(workspace) {

  @volatile var appTestsCompileHasRun: Boolean = false

  object app extends SampleModule {
    object test extends SampleTests {
      override def compile: T[CompilationResult] = Task {
        appTestsCompileHasRun = true
        Result.Failure("Compilation failed")
      }
    }
  }

  object core extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = Seq(stackSuite)
    }
  }

  object integrationTests extends ConsolidatedTest {
    def arguments: Scalatest.Consolidation.Arguments = Scalatest.Consolidation.select("app.test", "core.test").haltOnFailure
  }

  lazy val millDiscover: Discover = Discover[this.type]
}

private final class BuildWhoseAppTestsLeaveOutSlowTests(workspace: os.Path) extends SampleBuild(workspace) {

  object app extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = Seq(stackSuite)
      override def testArgsDefault: T[Seq[String]] = Task { Seq("-l", "samples.Slow") }
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}

private final class BuildWhoseCoreTestsRunAsABatch(workspace: os.Path) extends SampleBuild(workspace) {

  object app extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = Seq(stackSuite)
    }
  }

  object core extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = Seq(stackSuite)
      override def testBatchFrameworkTasks: T[Boolean] = Task { true }
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}
