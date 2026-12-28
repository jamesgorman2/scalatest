package org.scalatest.mill.modules

import mill.api.Discover
import mill.api.Logger
import mill.api.Result
import mill.api.Task
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.consolidation.testresults.state.ModuleResultStateBuilder
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.consolidation.testresults.state.NodeResultState.NotRunReason
import org.scalatest.matchers.should
import org.scalatest.mill.InMemoryJvmTestModule
import org.scalatest.mill.InMemoryJvmTestModule.Launch
import org.scalatest.mill.InMemoryTaskEvaluator
import org.scalatest.mill.SampleBuild
import org.scalatest.mill.SampleHalt
import org.scalatest.mill.SampleSelectedModule
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.mill.SteppedThreads
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.evaluation.MillTaskEvaluator
import org.scalatest.mill.workers.HaltOnFirstFailure
import org.scalatest.mill.workers.TestQueueDrain
import org.scalatest.mill.workers.WorkerExit
import org.scalatest.wordspec.AnyWordSpec

final class ModuleRunnerSpec extends AnyWordSpec with should.Matchers {

  /** Run the module's tests, halting on failure, without Mill's evaluator. Give the state that they leave. */
  private def runHaltingOnFailure(
      module: RunnableModule,
      testQueueDrain: TestQueueDrain,
      threads: SteppedThreads = new SteppedThreads
  ): ConsolidatedTestResultState = {
    val consolidation = SelectedModulesConsolidation.start(Nil)
    val evaluator = new InMemoryTaskEvaluator(threads, dest = os.pwd, nameOf = _ => None)
    val runner = new ModuleRunner(evaluator, consolidation, haltOnFailure = true, testQueueDrain)
    threads.start("module runner") { runner.run(Seq(module), _ => Logger.DummyLogger).fold(throw _, identity) }
    threads.awaitRest()
    evaluator.heldTasks.foreach(evaluator.run)
    consolidation.state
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

    "draining the queues after a failure throws" should {
      "attach what it threw to the root" in {
        TemporaryFolder.within("module-runner") { moduleDirectory =>
          val failingModule = new StubbedModule(ModuleName("lib.test"), moduleDirectory)({ (module, haltOnFirstFailure) =>
            module.start()
            queueTestClassIn(moduleDirectory)
            haltOnFirstFailure.halt()
            module.end()
            Result.Success(())
          })
          val drainThatThrows = new TestQueueDrain(
            deleteFile = _ => throw new IllegalStateException("the file is in use"),
            pause = () => throw new IllegalStateException("the pause failed")
          )

          runHaltingOnFailure(failingModule, drainThatThrows).attachments.failures shouldBe
            Seq("Could not stop the waiting test classes from starting: java.lang.IllegalStateException: the pause failed")
        }
      }
    }

    "another module lays out its queues while `scalatest/test` drains the queues after a failure" should {
      "start no worker of the other module" in {
        TemporaryFolder.within("module-runner") { moduleDirectory =>
          val threads = new SteppedThreads
          var sharedHalt = SampleHalt.never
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
            haltOnFirstFailure = sharedHalt
          )
          val failingModule = new StubbedModule(ModuleName("lib.test"), moduleDirectory)({ (module, haltOnFirstFailure) =>
            sharedHalt = haltOnFirstFailure
            threads.start("other module", onEnd = { hasOtherModuleEnded = true })(otherModule.run())
            threads.waitUntil(isOtherModuleLayingOutQueues)
            module.start()
            queueTestClassIn(moduleDirectory)
            haltOnFirstFailure.halt()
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
  }
}

/** @param runTests what the task of the module's tests does, given the module and what halts `scalatest/test` */
private final class StubbedModule(val name: ModuleName, val moduleDirectory: os.Path)(
    runTests: (ModuleResultStateBuilder, HaltOnFirstFailure) => Result[Unit]
) extends RunnableModule {

  def tasks: Seq[Task[?]] = Seq.empty

  def testRun(consolidation: ConsolidatedTestResultStateBuilder, haltOnFirstFailure: HaltOnFirstFailure): Task[Unit] =
    Task.Anon { runTests(consolidation.module(name), haltOnFirstFailure) }
}

private final class BuildWithoutModules(workspace: os.Path) extends SampleBuild(workspace) {

  lazy val millDiscover: Discover = Discover[this.type]
}
