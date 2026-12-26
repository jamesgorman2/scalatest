package org.scalatest.mill.modules

import mill.api.Logger
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.NodeOutcome
import org.scalatest.consolidation.testresults.state.NodeOutcome.NotRunReason
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.SampleBuild
import org.scalatest.mill.SampleSelectedModule
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.mill.evaluation.MillTaskEvaluator

final class SelectedModuleSpec extends AnyFreeSpec with should.Matchers {

  "The task that runs a selected module's tests" - {
    "where `scalatest/test` has halted before the task starts" - {
      "ends the module as not run" in {
        // Discovery throws, so a task that ignored `hasHalted` would fail the module without starting a process.
        SampleBuild.within(new BuildWhoseLibTestDiscoveryThrows(_)) { build =>
          val consolidation = SelectedModulesConsolidation.start(Nil)
          build.withEvaluator() { evaluator =>
            val taskEvaluator = new MillTaskEvaluator(evaluator, failFast = true)
            val testRun = SampleSelectedModule.readyToRun(build.lib.test, build.workspace, taskEvaluator).testRun(consolidation, hasHalted = () => true)
            taskEvaluator.evaluate(Seq(testRun), Logger.DummyLogger, onTaskFailure = () => ())
          }

          consolidation.state.modules.map(module => module.name -> module.outcome) shouldBe
            Seq(ModuleName("lib.test") -> Some(NodeOutcome.NotRun(NotRunReason.HaltOnFailure)))
        }
      }
    }
  }
}
