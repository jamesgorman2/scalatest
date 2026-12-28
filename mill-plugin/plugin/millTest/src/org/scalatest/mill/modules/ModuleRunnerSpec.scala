package org.scalatest.mill.modules

import mill.api.Discover
import mill.api.Logger
import mill.api.Result
import mill.api.Task
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.consolidation.testresults.state.ModuleResultStateBuilder
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.consolidation.testresults.state.NodeResultState.NotRunReason
import org.scalatest.matchers.should
import org.scalatest.mill.InMemoryJvmTestModule
import org.scalatest.mill.InMemoryJvmTestModule.Launch
import org.scalatest.mill.InMemoryTaskEvaluator
import org.scalatest.mill.SampleBuild
import org.scalatest.mill.SampleSelectedModule
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.mill.SteppedThreads
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.evaluation.MillTaskEvaluator
import org.scalatest.mill.workers.TestQueueDrain
import org.scalatest.mill.workers.WorkerExit
import org.scalatest.wordspec.AnyWordSpec

final class ModuleRunnerSpec extends AnyWordSpec with should.Matchers {

  /** Run the module's tests, halting on failure, without Mill's evaluator. */
  private def runHaltingOnFailure(
      module: RunnableModule,
      testQueueDrain: TestQueueDrain = new TestQueueDrain(),
      threads: SteppedThreads = new SteppedThreads
  ): Unit = {
    val evaluator = new InMemoryTaskEvaluator(threads, dest = os.pwd, nameOf = _ => None)
    val runner = new ModuleRunner(evaluator, SelectedModulesConsolidation.start(Nil), haltOnFailure = true, testQueueDrain)
    threads.start("module runner") { runner.run(Seq(module), _ => Logger.DummyLogger).fold(throw _, identity) }
    threads.awaitRest()
    evaluator.heldTasks.foreach(evaluator.run)
  }

  private def queueTestClassIn(moduleDirectory: os.Path): Unit = os.write(moduleDirectory / "test-classes" / "samples.StackSuite", "", createFolders = true)

  "Running a module's tests" when {
    "test discovery throws" should {
      "fail the module, and not the root, with what discovery threw" in {
        SampleBuild.within(new BuildWhoseLibTestDiscoveryThrows(_)) { build =>
          val consolidation = SelectedModulesConsolidation.start(Nil)
          build.withEvaluator() { evaluator =>
            val taskEvaluator = new MillTaskEvaluator(evaluator)
            val runnable = SampleSelectedModule.readyToRun(build.lib.test, build.workspace, taskEvaluator)
            new ModuleRunner(taskEvaluator, consolidation, haltOnFailure = true).run(Seq(runnable), _ => Logger.DummyLogger)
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
          val runnable = new StubbedModule(ModuleName("lib.test"), build.workspace)({ (module, _) =>
            module.start()
            module.end()
            Result.Failure("the task failed after the module ended")
          })
          build.withEvaluator() { evaluator =>
            new ModuleRunner(new MillTaskEvaluator(evaluator), consolidation, haltOnFailure = true).run(Seq(runnable), _ => Logger.DummyLogger)
          } shouldBe Right(())

          val state = consolidation.state
          state.modules.map(module => (module.name, module.attachments.failures, module.failed)) shouldBe Seq((ModuleName("lib.test"), Seq.empty, false))
          state.attachments.failures shouldBe Seq("lib.test failed after its tests ended: the task failed after the module ended")
        }
      }
    }

    "another module lays out its queues while `scalatest/test` drains the queues after a failure" should {
      "start no worker of the other module" in {
        TemporaryFolder.within("module-runner") { moduleDirectory =>
          val threads = new SteppedThreads
          var hasHalted: () => Boolean = () => false
          var isOtherModuleLayingOutQueues = false
          var isDraining = false
          var hasOtherModuleEnded = false

          val otherModule = new InMemoryJvmTestModule(
            InMemoryJvmTestModule.planOf(1),
            { _ =>
              threads.locked { isOtherModuleLayingOutQueues = true }
              threads.waitUntil(isDraining)
              Seq(Launch.exiting(WorkerExit.WithResult))
            },
            hasHalted = () => hasHalted()
          )
          val failingModule = new StubbedModule(ModuleName("lib.test"), moduleDirectory)({ (module, isHalted) =>
            hasHalted = isHalted
            threads.start("other module", onEnd = { hasOtherModuleEnded = true })(otherModule.run())
            threads.waitUntil(isOtherModuleLayingOutQueues)
            module.start()
            queueTestClassIn(moduleDirectory)
            module.addFailure("a worker died")
            module.end()
            Result.Success(())
          })
          val drainUntilOtherModuleEnds = new TestQueueDrain(deleteFile = { _ =>
            threads.locked { isDraining = true }
            threads.waitUntil(hasOtherModuleEnded)
          })
          runHaltingOnFailure(failingModule, drainUntilOtherModuleEnds, threads)

          (otherModule.state.outcome, otherModule.eventLogFiles) shouldBe ((Some(NodeResultState.NotRun(NotRunReason.HaltOnFailure)), Nil))
        }
      }
    }

    "there is a second failure" should {
      "not drain the queues again" in {
        TemporaryFolder.within("module-runner") { moduleDirectory =>
          val module = new StubbedModule(ModuleName("lib.test"), moduleDirectory)({ (module, _) =>
            module.start()
            module.addFailure("a worker died")
            queueTestClassIn(moduleDirectory)
            module.addFailure("another worker died")
            module.end()
            Result.Success(())
          })
          runHaltingOnFailure(module)

          os.list(moduleDirectory / "test-classes").map(_.last) shouldBe Seq("samples.StackSuite")
        }
      }
    }
  }
}

/** @param runTests what the task of the module's tests does, given the module and whether `scalatest/test` has halted */
private final class StubbedModule(val name: ModuleName, val moduleDirectory: os.Path)(
    runTests: (ModuleResultStateBuilder, () => Boolean) => Result[Unit]
) extends RunnableModule {

  def tasks: Seq[Task[?]] = Seq.empty

  def testRun(consolidation: ConsolidatedTestResultStateBuilder, hasHalted: () => Boolean): Task[Unit] =
    Task.Anon { runTests(consolidation.module(name), hasHalted) }
}

private final class BuildWithoutModules(workspace: os.Path) extends SampleBuild(workspace) {

  lazy val millDiscover: Discover = Discover[this.type]
}
