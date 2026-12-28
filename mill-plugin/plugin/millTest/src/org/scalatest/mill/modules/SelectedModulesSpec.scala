package org.scalatest.mill.modules

import mill.api.Discover
import mill.api.Logger
import mill.api.Task
import mill.api.Task.Simple as T
import mill.javalib.Dep
import mill.javalib.JavaModule
import mill.javalib.api.CompilationResult
import mill.util.TokenReaders.*
import org.scalatest.consolidation.CapturedIO
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ModuleResultState
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.consolidation.testresults.state.NodeResultState.NotRunReason
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.JsonOutputRoot
import org.scalatest.mill.SampleBuild
import org.scalatest.mill.SampleModule
import org.scalatest.mill.SampleSelectedModule
import org.scalatest.mill.SampleSuite
import org.scalatest.mill.SampleTest
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.mill.arguments.ModuleSelectorArgument
import org.scalatest.mill.evaluation.MillTaskEvaluator

final class SelectedModulesSpec extends AnyFreeSpec with should.Matchers {

  private val appTest: ModuleName = ModuleName("app.test")

  private val libTest: ModuleName = ModuleName("lib.test")

  private val utilTest: ModuleName = ModuleName("util.test")

  private val causedByRootFailure: Seq[String] = Seq("the tests did not run, because of a failure attached to the root")

  private def failuresOf(modules: Seq[ModuleResultState]): Seq[(ModuleName, Seq[String])] = modules.map(module => module.name -> module.attachments.failures)

  private def modulesNotRun(modules: Seq[ModuleResultState]): Seq[ModuleName] =
    modules.filter(_.outcome.contains(NodeResultState.NotRun(NotRunReason.HaltOnFailure))).map(_.name)

  /** Runs the tests of the selected modules one after another. Returns the result and the state of each module. */
  private def run(
      build: os.Path => SampleBuild,
      selectors: Seq[String],
      haltOnFailure: Boolean
  ): (Either[ScalatestCommandException, Unit], Seq[ModuleResultState]) =
    SampleBuild.within(build) { sampleBuild =>
      sampleBuild.withEvaluator(failFast = false, threads = 1) { evaluator =>
        val consolidation = SelectedModulesConsolidation.start(Nil)
        val moduleSelectors = ModuleSelectors(
          selectors = selectors.map(ModuleSelectorArgument(_)),
          haltOnFailure = haltOnFailure,
          moduleResolver = MillModuleResolver.from(evaluator, SampleSelectedModule.of(_, sampleBuild.workspace))
        )
        val result = moduleSelectors(new MillTaskEvaluator(evaluator), consolidation).flatMap(_.runTests(_ => Logger.DummyLogger))
        (result, consolidation.state.modules)
      }
    }

  "Selected modules, one of which is not a test module" - {
    "give the modules whose check failed sorted by name, whatever the order of their selectors" in {
      val (result, _) = run(new BuildWhoseLibTestIsNotATestModule(_), Seq("util.test", "lib.test", "app.test"), haltOnFailure = false)
      result shouldBe Left(
        ScalatestCommandException.NotTestModules(
          Seq(NotTestModuleReason.InvalidScalaTestVersion(libTest, None)),
          Seq(
            ModuleStartFailure(appTest, "app.test.testArgsDefault the arguments of app.test are lost"),
            ModuleStartFailure(utilTest, "util.test.testArgsDefault the arguments of util.test are lost")
          )
        )
      )
    }
  }

  "Selected modules that halt on a failure" - {
    "if a module's check fails," - {
      "still check the next module, and end a module that can run as not run" in {
        val (result, modules) = run(new BuildWhoseLibAndUtilTestChecksFail(_), Seq("__.test"), haltOnFailure = true)
        result shouldBe Right(())
        failuresOf(modules) shouldBe Seq(
          appTest -> Nil,
          libTest -> Seq("lib.test.testArgsDefault the arguments of lib.test are lost"),
          utilTest -> Seq("util.test.testArgsDefault the arguments of util.test are lost")
        )
        modulesNotRun(modules) shouldBe Seq(appTest)
      }
    }

    "if a module's run fails," - {
      "do not start the next module's tests, and end that module as not run" in {
        val (result, modules) = run(new BuildWhoseAppTestCompileFails(_), Seq("__.test"), haltOnFailure = true)
        result shouldBe Right(())
        failuresOf(modules) shouldBe Seq(appTest -> Seq("app.test.compile the disk is full"), libTest -> Nil)
        modulesNotRun(modules) shouldBe Seq(libTest)
      }
    }

    "if a task throws a fatal error and then another module's run fails," - {
      "fail each module whose tests did not start, because of the root's failure, and do not end any module as not run" in {
        val (result, modules) = run(new BuildWhoseAppTestCompileRunsOutOfMemory(_), Seq("__.test"), haltOnFailure = true)
        result shouldBe Right(())
        failuresOf(modules) shouldBe Seq(appTest, libTest, utilTest).map(_ -> causedByRootFailure)
        modulesNotRun(modules) shouldBe empty
      }
    }
  }

  "Where the check of one of two modules that depend on a task fails" - {
    "the output of that task is captured against the root" in {
      SampleBuild.within(new BuildWhoseTestsShareACompile(_)) { build =>
        build.scalatestTest("app.test", "lib.test", "-fJ", "report.json")

        val report = JsonOutputRoot.read(os.read(build.workspace / "report.json"))
        (report.capturedLines, report.capturedLinesOf(appTest)) shouldBe ((Seq(CapturedIO.Stderr("[warn] deprecated API\n")), Seq.empty))
      }
    }
  }
}

private val stackSuite: SampleSuite = SampleSuite("StackSuite", Seq(SampleTest("pushes")))

private final class BuildWhoseLibTestIsNotATestModule(workspace: os.Path) extends SampleBuild(workspace) {

  object app extends SampleModule {
    object test extends SampleTests {
      override def testArgsDefault: T[Seq[String]] = Task { throw new IllegalStateException("the arguments of app.test are lost") }
    }
  }

  object lib extends SampleModule {
    object test extends SampleTests {
      override def mvnDeps: T[Seq[Dep]] = Task { Seq.empty[Dep] }
    }
  }

  object util extends SampleModule {
    object test extends SampleTests {
      override def testArgsDefault: T[Seq[String]] = Task { throw new IllegalStateException("the arguments of util.test are lost") }
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}

private final class BuildWhoseLibAndUtilTestChecksFail(workspace: os.Path) extends SampleBuild(workspace) {

  object app extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = Seq(stackSuite)
    }
  }

  object lib extends SampleModule {
    object test extends SampleTests {
      override def testArgsDefault: T[Seq[String]] = Task { throw new IllegalStateException("the arguments of lib.test are lost") }
    }
  }

  object util extends SampleModule {
    object test extends SampleTests {
      override def testArgsDefault: T[Seq[String]] = Task { throw new IllegalStateException("the arguments of util.test are lost") }
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}

private final class BuildWhoseAppTestCompileFails(workspace: os.Path) extends SampleBuild(workspace) {

  object app extends SampleModule {
    object test extends SampleTests {
      override def compile: T[CompilationResult] = Task { throw new IllegalStateException("the disk is full") }
    }
  }

  object lib extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = Seq(stackSuite)
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}

private final class BuildWhoseAppTestCompileRunsOutOfMemory(workspace: os.Path) extends SampleBuild(workspace) {

  object app extends SampleModule {
    object test extends SampleTests {
      override def compile: T[CompilationResult] = Task { throw new OutOfMemoryError("Java heap space") }
    }
  }

  object lib extends SampleModule {
    object test extends SampleTests {
      override def compile: T[CompilationResult] = Task { throw new IllegalStateException("the disk is full") }
    }
  }

  object util extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = Seq(stackSuite)
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}

private final class BuildWhoseTestsShareACompile(workspace: os.Path) extends SampleBuild(workspace) {

  object core extends SampleModule {
    override def compile: T[CompilationResult] = Task {
      Task.log.info("[warn] deprecated API")
      super.compile()
    }
  }

  object app extends SampleModule {
    override def moduleDeps: Seq[JavaModule] = Seq(core)
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = Seq(stackSuite)
    }
  }

  object lib extends SampleModule {
    override def moduleDeps: Seq[JavaModule] = Seq(core)
    object test extends SampleTests {
      override def mvnDeps: T[Seq[Dep]] = Task { super.mvnDeps() :+ Dep.parse("com.example:absent:0.0.1") }
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}
