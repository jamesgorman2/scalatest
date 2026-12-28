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
import org.scalatest.mill.SampleHalt
import org.scalatest.mill.SampleModule
import org.scalatest.mill.SampleSelectedModule
import org.scalatest.mill.SampleSuite
import org.scalatest.mill.SampleTest
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.mill.evaluation.MillTaskEvaluator

final class SelectedModuleSpec extends AnyFreeSpec with should.Matchers {

  "The task that runs a selected module's tests" - {
    "lays out the queues in the module directory" in {
      // Halting after the first check for a halt, and before the queue is laid out, leaves the class in the queue and starts
      // no process.
      val haltOnFirstFailure = SampleHalt.atFirstFailure()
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

    "where `scalatest/test` has halted before the task starts" - {
      "ends the module as not run" in {
        // Discovery throws, so a task that ignored the halt would fail the module without starting a process.
        SampleBuild.within(new BuildWhoseLibTestDiscoveryThrows(_)) { build =>
          val consolidation = SelectedModulesConsolidation.start(Nil)
          build.withEvaluator() { evaluator =>
            val taskEvaluator = new MillTaskEvaluator(evaluator)
            val testRun =
              SampleSelectedModule.readyToRun(build.lib.test, build.workspace, taskEvaluator).testRun(consolidation, SampleHalt.alreadyHalted)
            taskEvaluator.evaluate(Seq(testRun), Logger.DummyLogger, onTaskFailure = None)
          }

          consolidation.state.modules.map(module => module.name -> module.outcome) shouldBe
            Seq(ModuleName("lib.test") -> Some(NodeResultState.NotRun(NotRunReason.HaltOnFailure)))
        }
      }
    }
  }
}

/** @param onDiscovery called as `scalatest/test` discovers the tests of `lib.test` */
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
