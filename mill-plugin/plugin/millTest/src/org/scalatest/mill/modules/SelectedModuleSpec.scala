package org.scalatest.mill.modules

import mill.api.Discover
import mill.api.Logger
import mill.util.TokenReaders.*
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.consolidation.testresults.state.NodeResultState.NotRunReason
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.SampleBuild
import org.scalatest.mill.SampleModule
import org.scalatest.mill.SampleSelectedModule
import org.scalatest.mill.SampleSuite
import org.scalatest.mill.SampleTest
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.mill.evaluation.MillTaskEvaluator

final class SelectedModuleSpec extends AnyFreeSpec with should.Matchers {

  "The task that runs a selected module's tests" - {
    "lays out the queues in the module directory" in {
      SampleBuild.within(new BuildWithOneSuite(_)) { build =>
        build.withEvaluator() { evaluator =>
          val taskEvaluator = new MillTaskEvaluator(evaluator)
          val runnable = SampleSelectedModule.readyToRun(build.lib.test, build.workspace, taskEvaluator)
          def isQueueLaidOut: Boolean = os.walk(build.workspace / "modules").exists(_.last == "test-classes")
          // Halting once the queue is laid out leaves the class in it, and starts no process.
          val testRun = runnable.testRun(SelectedModulesConsolidation.start(Nil), hasHalted = () => isQueueLaidOut)
          taskEvaluator.evaluate(Seq(testRun), Logger.DummyLogger, onTaskFailure = None)

          os.list(runnable.moduleDirectory / "test-classes").map(_.last) shouldBe Seq("samples.StackSuite")
        }
      }
    }

    "where `scalatest/test` has halted before the task starts" - {
      "ends the module as not run" in {
        // Discovery throws, so a task that ignored `hasHalted` would fail the module without starting a process.
        SampleBuild.within(new BuildWhoseLibTestDiscoveryThrows(_)) { build =>
          val consolidation = SelectedModulesConsolidation.start(Nil)
          build.withEvaluator() { evaluator =>
            val taskEvaluator = new MillTaskEvaluator(evaluator)
            val testRun = SampleSelectedModule.readyToRun(build.lib.test, build.workspace, taskEvaluator).testRun(consolidation, hasHalted = () => true)
            taskEvaluator.evaluate(Seq(testRun), Logger.DummyLogger, onTaskFailure = None)
          }

          consolidation.state.modules.map(module => module.name -> module.outcome) shouldBe
            Seq(ModuleName("lib.test") -> Some(NodeResultState.NotRun(NotRunReason.HaltOnFailure)))
        }
      }
    }
  }
}

private final class BuildWithOneSuite(workspace: os.Path) extends SampleBuild(workspace) {

  object lib extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = Seq(SampleSuite("StackSuite", Seq(SampleTest("pushes"))))
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}
