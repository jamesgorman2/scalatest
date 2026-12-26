package org.scalatest.mill.modules

import mill.api.Discover
import mill.api.Logger
import mill.api.Result
import mill.api.Task
import mill.util.TokenReaders.*
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidationStateBuilder
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.matchers.should
import org.scalatest.mill.InMemoryBuild
import org.scalatest.mill.InMemoryTestClass
import org.scalatest.mill.InMemoryTestModule
import org.scalatest.mill.SampleBuild
import org.scalatest.mill.SampleModule
import org.scalatest.mill.SampleSelectedModule
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.mill.evaluation.MillTaskEvaluator
import org.scalatest.wordspec.AnyWordSpec

final class ModuleRunnerSpec extends AnyWordSpec with should.Matchers {

  private val coreTest: InMemoryTestModule = moduleWithOneTest("core.test", "core.LedgerSpec")

  private val coreTestWhoseDiscoveryRunsOutOfMemory: InMemoryTestModule = coreTest.copy(discoveryError = Some(new OutOfMemoryError("Java heap space")))

  private val apiTest: InMemoryTestModule = moduleWithOneTest("api.test", "api.OrdersSpec")

  private val webTest: InMemoryTestModule = moduleWithOneTest("web.test", "web.PageSpec")

  private def moduleWithOneTest(module: String, testClass: String): InMemoryTestModule =
    InMemoryTestModule(ModuleName(module), forkGroups = Seq(Seq(InMemoryTestClass(TestClassName(testClass), tests = Seq(TestName("the only test"))))))

  /** Check the modules, then hold the task that runs each one's tests. */
  private def withHeldTestRunsOf[A](modules: InMemoryTestModule*)(test: InMemoryBuild => A): A =
    InMemoryBuild.within(modules*) { build =>
      build.startScalatestTestHaltingOnFailure(modules.map(_.name.value)*)
      build.runChecks()
      test(build)
    }

  private def failATestOf(build: InMemoryBuild, module: InMemoryTestModule): Unit = {
    val selected = build.selectedModule(module.name)
    build.run(selected.testRun)
    val worker = selected.testWorkers.head
    worker.start()
    worker.startNextTestClass()
    worker.fail(worker.startNextTest())
  }

  "Running a module's tests" when {
    "test discovery throws" should {
      "fail the module, and not the root, with what discovery threw" in {
        SampleBuild.within(new BuildWhoseLibTestDiscoveryThrows(_)) { build =>
          val consolidation = SelectedModulesConsolidation.start(Nil)
          build.withEvaluator() { evaluator =>
            val taskEvaluator = new MillTaskEvaluator(evaluator, failFast = true)
            val selected = SampleSelectedModule.of(build.lib.test, build.workspace)
            val runnable = new ModuleRunChecker(taskEvaluator).check(Seq(selected), _ => Logger.DummyLogger).toTry.get.runnable
            new ModuleRunner(taskEvaluator, consolidation, haltOnFailure = true).run(runnable, _ => Logger.DummyLogger)
          }

          val state = consolidation.state
          state.modules.map(module => module.name -> module.attachments.failures) shouldBe Seq(ModuleName("lib.test") -> Seq("discovery broke"))
          state.attachments.failures shouldBe empty
        }
      }
    }

    "the task that runs them fails after the module ended without a failure" should {
      "attach that failure to the root, and leave the module as it ended" in {
        SampleBuild.within(new BuildWithoutModules(_)) { build =>
          val consolidation = SelectedModulesConsolidation.start(Nil)
          val runnable = new ModuleWhoseTestRunFailsAfterItEnded(ModuleName("lib.test"))
          build.withEvaluator() { evaluator =>
            new ModuleRunner(new MillTaskEvaluator(evaluator, failFast = true), consolidation, haltOnFailure = true).run(Seq(runnable), _ => Logger.DummyLogger)
          } shouldBe Right(())

          val state = consolidation.state
          state.modules.map(module => (module.name, module.attachments.failures, module.failed)) shouldBe Seq((ModuleName("lib.test"), Seq.empty, false))
          state.attachments.failures shouldBe Seq("lib.test failed after its tests ended: the task failed after the module ended")
        }
      }
    }
  }

  "Running the tests of several modules, halting on failure" when {
    "a module compiles once `scalatest/test` has halted" should {
      "not start that module's tests" in {
        withHeldTestRunsOf(coreTest, webTest) { build =>
          failATestOf(build, coreTest)
          val web = build.selectedModule(webTest.name)
          web.hasCompiled shouldBe false
          build.finish()

          (web.hasCompiled, web.testClassesStarted) shouldBe ((true, Nil))
        }
      }
    }

    "the task that runs a module's tests throws a fatal error" should {
      "start the tests of another module" in {
        withHeldTestRunsOf(coreTestWhoseDiscoveryRunsOutOfMemory, webTest) { build =>
          build.run(build.selectedModule(coreTest.name).testRun)
          build.finish()

          build.selectedModule(webTest.name).testClassesStarted should not be empty
        }
      }

      "not start the tests of another module once a test has failed" in {
        withHeldTestRunsOf(coreTestWhoseDiscoveryRunsOutOfMemory, apiTest, webTest) { build =>
          build.run(build.selectedModule(coreTest.name).testRun)
          failATestOf(build, apiTest)
          build.finish()

          build.selectedModule(webTest.name).testClassesStarted shouldBe empty
        }
      }
    }
  }
}

private final class ModuleWhoseTestRunFailsAfterItEnded(val name: ModuleName) extends RunnableModule {

  def tasks: Seq[Task[?]] = Seq.empty

  def testRun(consolidation: ConsolidationStateBuilder, hasHalted: () => Boolean): Task[Unit] =
    Task.Anon {
      consolidation.module(name).start()
      consolidation.module(name).end()
      Result.Failure("the task failed after the module ended")
    }
}

private final class BuildWithoutModules(workspace: os.Path) extends SampleBuild(workspace) {

  lazy val millDiscover: Discover = Discover[this.type]
}

private final class BuildWhoseLibTestDiscoveryThrows(workspace: os.Path) extends SampleBuild(workspace) {

  object lib extends SampleModule {
    object test extends SampleTests {
      override def discoveryFailure: Option[String] = Some("discovery broke")
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}
