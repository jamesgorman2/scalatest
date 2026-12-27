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
import org.scalatest.consolidation.testresults.state.BuildTool
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.ConsolidatedTest
import org.scalatest.mill.JsonOutputRoot
import org.scalatest.mill.MillsConsole
import org.scalatest.mill.SampleBuild
import org.scalatest.mill.SampleModule
import org.scalatest.mill.SampleSuite
import org.scalatest.mill.SampleTest
import org.scalatest.mill.SampleTestName
import org.scalatest.mill.Scalatest
import org.scalatest.mill.arguments.ConsolidationArguments
import org.scalatest.mill.arguments.ModuleSelectorArgument
import org.scalatest.mill.evaluation.MillTaskEvaluator
import org.scalatest.mill.modules.MillModuleResolver
import org.scalatest.mill.modules.SelectedModule
import org.scalatest.mill.output.OutputCapture
import scala.util.Try

final class ScalatestCommandSpec extends AnyFreeSpec with should.Matchers {

  "scalatest/test" - {
    "where the tests of one of two modules fail" - {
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
            "Suites: 2 of 2 completed, 0 aborted. Tests: 2 of 2 run: succeeded 1, failed 1, canceled 0, ignored 0, pending 0"
          )
          val report = reportOf(build)
          report.moduleNodeNames shouldBe Seq("app.test", "core.test")
          Seq("pushes", "polls").map(report.testNode(_).outcome) shouldBe Seq(Some("succeeded"), Some("failed"))
        }
      }
    }

    "where a selected module is not a test module of this release" - {
      "fails before any test starts, naming that module, and writes no consolidated output" in {
        SampleBuild.within(new BuildWhoseCoreTestsDoNotUseThisRelease(_)) { build =>
          val run = build.scalatestTest("__.test", "-fJ", "report.json")

          run.result.left.getOrElse("") should include("core.test must depend on com.edc::scalatest::")
          build.testsRun shouldBe empty
          (run.stdout, os.exists(build.workspace / "report.json")) shouldBe (("", false))
        }
      }
    }

    "where a task that a module's tests depend on throws" - {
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

    "where a module's tests do not compile" - {
      for (
        (asked, command) <- Seq(
          "halting on failure because its command line asks for it" -> Seq("scalatest/test", "--halt-on-failure", "app.test", "core.test"),
          "halting on failure because the `ConsolidatedTest` module that runs it asks for it" -> Seq("integrationTests")
        )
      ) {
        s"$asked, does not start the tests of the next module" in {
          SampleBuild.within(new BuildWhoseAppTestsDoNotCompile(_)) { build =>
            // Mill's own fail-fast is off, so only the command's can keep the tests of `core.test` from starting.
            build.run(command, keepGoing = true, threads = 1)

            if (!build.hasRunAppTestsCompile) fail("app.test.compile did not run")
            build.testsRun shouldBe empty
          }
        }
      }
    }

    "where Mill's evaluation of the modules' checks throws" - {
      "fails the root with what the evaluation threw, and each module because its tests did not run, and writes the consolidated output" in {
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

    "where Mill's evaluation of the modules' tests throws" - {
      "drops a line that a task writes afterwards, without throwing" in {
        SampleBuild.within(new BuildWhoseCoreTestsCompileThrows(_, new OutOfMemoryError("Java heap space"))) { build =>
          build.withEvaluator() { evaluator =>
            val console = new MillsConsole
            val command = new ScalatestCommand(
              buildTool = BuildTool("Mill", "1.3.1"),
              moduleResolverFrom = settings => MillModuleResolver.from(evaluator, new SelectedModule.Impl(_, settings)),
              taskEvaluator = new MillTaskEvaluator(evaluator),
              now = () => Instant.now(),
              outputCapture = new OutputCapture(console.log, StandardCharsets.UTF_8),
              workspaceRoot = build.workspace,
              moduleTestOutputRoot = os.temp.dir(dir = build.workspace, deleteOnExit = false)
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

    "where a module has its own ScalaTest arguments" - {
      "gives its test worker both those and the command's" in {
        SampleBuild.within(new BuildWhoseAppTestsLeaveOutSlowTests(_)) { build =>
          build.scalatestTest("app.test", "--", "-Dstage=ci").result shouldBe Right(())

          build.testArgumentsOfWorkers("app.test") shouldBe Seq(Seq("-Dstage=ci", "-l", "samples.Slow"))
        }
      }
    }
  }

  private def reportOf(build: SampleBuild): JsonOutputRoot = JsonOutputRoot.read(os.read(build.workspace / "report.json"))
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

  @volatile var hasRunAppTestsCompile: Boolean = false

  object app extends SampleModule {
    object test extends SampleTests {
      override def compile: T[CompilationResult] = Task {
        hasRunAppTestsCompile = true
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
