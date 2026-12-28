package org.scalatest.mill.modules

import mill.api.Discover
import mill.api.Logger
import mill.api.ModuleRef
import mill.api.PathRef
import mill.api.Task
import mill.api.Task.Simple as T
import mill.api.Task.Worker
import mill.javalib.JvmWorkerModule
import mill.javalib.api.internal.InternalJvmWorkerApi
import mill.util.TokenReaders.*
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.consolidation.testresults.state.NodeResultState.NotRunReason
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.DiscoveringJvmWorker
import org.scalatest.mill.SampleBuild
import org.scalatest.mill.SampleHaltOnFirstFailure
import org.scalatest.mill.SampleModule
import org.scalatest.mill.SampleSelectedModule
import org.scalatest.mill.SampleSuite
import org.scalatest.mill.SampleTest
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.mill.evaluation.MillTaskEvaluator

final class SelectedModuleSpec extends AnyFreeSpec with should.Matchers {

  "The task that runs a selected module's tests" - {
    "creates the queues in the module directory" in {
      // `scalatest/test` halts after the task has first checked for that, and before the task creates the queue. The class
      // therefore stays in the queue, and no process starts.
      val haltOnFirstFailure = SampleHaltOnFirstFailure.enabled()
      SampleBuild.within(new BuildWithOneSuite(_, onDiscovery = () => haltOnFirstFailure.halt())) { build =>
        build.withEvaluator() { evaluator =>
          val taskEvaluator = new MillTaskEvaluator(evaluator)
          val runnable = SampleSelectedModule.readyToRun(build.lib.test, build.workspace, taskEvaluator)
          val testRun = runnable.testRun(SelectedModulesConsolidation.start(Nil), haltOnFirstFailure)
          taskEvaluator.evaluate(Seq(testRun), Logger.DummyLogger, onTaskFailure = None)

          os.list(runnable.moduleDirectory / "test-classes").map(_.last) shouldBe Seq("samples.StackSuite")
        }
      }
    }

    "if `scalatest/test` has halted before the task starts," - {
      "ends the module as not run" in {
        // Test discovery throws, so if the task did not check that `scalatest/test` had halted, the module would fail.
        SampleBuild.within(new BuildWhoseLibTestDiscoveryThrows(_)) { build =>
          val consolidation = SelectedModulesConsolidation.start(Nil)
          build.withEvaluator() { evaluator =>
            val taskEvaluator = new MillTaskEvaluator(evaluator)
            val testRun =
              SampleSelectedModule.readyToRun(build.lib.test, build.workspace, taskEvaluator).testRun(consolidation, SampleHaltOnFirstFailure.alreadyHalted)
            taskEvaluator.evaluate(Seq(testRun), Logger.DummyLogger, onTaskFailure = None)
          }

          consolidation.state.modules.map(module => module.name -> module.outcome) shouldBe
            Seq(ModuleName("lib.test") -> Some(NodeResultState.NotRun(NotRunReason.HaltOnFailure)))
        }
      }
    }
  }
}

/** @param onDiscovery called when `scalatest/test` discovers the tests of `lib.test` */
private final class BuildWithOneSuite(workspace: os.Path, onDiscovery: () => Unit) extends SampleBuild(workspace) {

  object lib extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = Seq(SampleSuite("StackSuite", Seq(SampleTest("pushes"))))
      override def jvmWorker: ModuleRef[JvmWorkerModule] = ModuleRef(discoveryWorker)
    }
  }

  object discoveryWorker extends JvmWorkerModule {
    override def scalalibClasspath: T[Seq[PathRef]] = Task { Seq.empty[PathRef] }
    override def testrunnerEntrypointClasspath: T[Seq[PathRef]] = Task { Seq.empty[PathRef] }
    override def internalWorker: Worker[InternalJvmWorkerApi] = Task.Worker {
      new DiscoveringJvmWorker(
        discoverTests = SampleSuite.classNamesIn,
        getTestTasks = { discovery =>
          onDiscovery()
          SampleSuite.classNamesIn(discovery.testCp)
        }
      )
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}
