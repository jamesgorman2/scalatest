package org.scalatest.mill.modules

import mill.api.Discover
import mill.api.Logger
import mill.api.Task
import mill.api.Task.Simple as T
import mill.javalib.Dep
import mill.javalib.TestModule
import mill.scalajslib.ScalaJSModule
import mill.util.TokenReaders.*
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.mill.SampleBuild
import org.scalatest.mill.SampleModule
import org.scalatest.mill.SampleSelectedModule
import org.scalatest.mill.evaluation.EvaluatedTasks
import org.scalatest.mill.evaluation.MillTaskEvaluator
import org.scalatest.mill.evaluation.TaskEvaluator
import org.scalatest.wordspec.AnyWordSpec

final class ModuleRunCheckerSpec extends AnyWordSpec with should.Matchers {

  "Checking which modules can run" when {
    "one module can, some are not test modules and the checks of others fail" should {
      "give each kind sorted by name, and check only the JVM modules" in {
        SampleBuild.within(new BuildOfModulesThatCannotRun(_)) { build =>
          build.withEvaluator(failFast = false) { evaluator =>
            val modules = Seq(build.app.test, build.core.test, build.js.test, build.lib.test, build.util.test)
              .map(SampleSelectedModule.of(_, build.workspace))
            val result = new ModuleRunChecker(new MillTaskEvaluator(evaluator)).check(modules, _ => Logger.DummyLogger).toTry.get

            result.notTestModules shouldBe
              Seq(NotTestModuleReason.InvalidScalaTestVersion(ModuleName("core.test"), None), NotTestModuleReason.NotJvm(ModuleName("js.test")))
            result.startFailures.map(_.module) shouldBe Seq(ModuleName("app.test"), ModuleName("util.test"))
            result.startFailures.head.message should include("com.example:absent:0.0.1")
            result.startFailures.last.message shouldBe "util.test.testArgsDefault the arguments of util.test are lost"
            result.runnable.map(_.name) shouldBe Seq(ModuleName("lib.test"))
          }
        }
      }
    }

    "a check did not run, although no task that it depends on failed" should {
      "throw an error that names the module" in {
        SampleBuild.within(new BuildOfModulesThatCannotRun(_)) { build =>
          val checker = new ModuleRunChecker(EvaluatorThatSkipsEveryTask)
          val modules = Seq(SampleSelectedModule.of(build.lib.test, build.workspace))

          the[IllegalStateException] thrownBy checker.check(modules, _ => Logger.DummyLogger) should have message
            "the check of lib.test did not run, although no task that it depends on failed"
        }
      }
    }
  }
}

private object EvaluatorThatSkipsEveryTask extends TaskEvaluator {

  def evaluate[T](tasks: Seq[Task[T]], logger: Logger, onTaskFailure: Option[() => Unit]): Either[Throwable, EvaluatedTasks[Task[?]]] =
    Right(new EvaluatedTasks(outcomes = Map.empty, _.inputs, name = _ => None))
}

private final class BuildOfModulesThatCannotRun(workspace: os.Path) extends SampleBuild(workspace) {

  object app extends SampleModule {
    object test extends SampleTests {
      override def mvnDeps: T[Seq[Dep]] = Task { super.mvnDeps() :+ Dep.parse("com.example:absent:0.0.1") }
    }
  }

  object core extends SampleModule {
    object test extends SampleTests {
      override def mvnDeps: T[Seq[Dep]] = Task { Seq.empty[Dep] }
    }
  }

  object js extends ScalaJSModule {
    def scalaVersion: T[String] = Task { "3.3.8" }
    def scalaJSVersion: T[String] = Task { "1.20.2" }

    object test extends ScalaJSTests, TestModule.ScalaTest {
      override def testArgsDefault: T[Seq[String]] = Task { throw new IllegalStateException("js.test was checked") }
    }
  }

  object lib extends SampleModule {
    object test extends SampleTests
  }

  object util extends SampleModule {
    object test extends SampleTests {
      override def testArgsDefault: T[Seq[String]] = Task { throw new IllegalStateException("the arguments of util.test are lost") }
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}
