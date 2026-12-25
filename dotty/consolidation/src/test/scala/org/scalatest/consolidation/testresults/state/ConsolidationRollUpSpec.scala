package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ConsolidationRollUpSpec extends AnyWordSpec with should.Matchers with StateBuilders with ModuleRuns {

  "A consolidation" when {
    "a failure is attached to it, and no module has failed" should {
      "have failed, with no module failed" in {
        val consolidation = started()
        endedRunOfModuleWhereAddsEndedWith(consolidation, core, "TestSucceeded")
        consolidation.addFailure("discovery failed")
        val state = consolidation.state
        (state.failed, failedModuleNames(state)) shouldBe ((true, Vector.empty))
      }
    }

    "nothing is attached to it, and no module has failed" should {
      "not have failed" in {
        val consolidation = started()
        endedRunOfModuleWhereAddsEndedWith(consolidation, core, "TestSucceeded")
        consolidation.module(core).end()
        consolidation.end()
        consolidation.state.failed shouldBe false
      }
    }

    "no tests matched in one of its modules, and no module has failed" should {
      "not have failed" in {
        val consolidation = started()
        endedRunOfModuleWhereAddsEndedWith(consolidation, core, "TestSucceeded")
        consolidation.module(api).noTestsMatched()
        consolidation.state.failed shouldBe false
      }
    }

    "a test in one of its modules failed" should {
      "have failed" in {
        val consolidation = started()
        endedRunOfModuleWhereAddsEndedWith(consolidation, core, "TestFailed")
        consolidation.state.failed shouldBe true
      }
    }

    "ended after a failure was attached to a module" should {
      "have failed and ended, still with that module failed" in {
        val consolidation = started()
        consolidation.module(core).addFailure("the tests of core.test did not start")
        consolidation.end()
        val state = consolidation.state
        (state.failed, state.complete, failedModuleNames(state)) shouldBe ((true, true, Vector(core)))
      }
    }

    "only a module has a failure attached" should {
      "have no outcome" in {
        val consolidation = started()
        consolidation.module(core).addFailure("core.test.compile failed")
        consolidation.end()
        consolidation.state.outcome shouldBe None
      }
    }

    "only output is attached to it" should {
      "have no outcome" in {
        val consolidation = started()
        consolidation.add(stdout("discovering tests"))
        consolidation.end()
        consolidation.state.outcome shouldBe None
      }
    }

    "given modules whose names differ in case" should {
      "hold them ordered by character code, upper case first" in {
        val consolidation = started()
        endedRunOfModuleWhereAddsEndedWith(consolidation, ModuleName("b.test"), "TestFailed")
        Vector("B.test", "a.test").foreach(name => consolidation.module(ModuleName(name)).addFailure("the module's tests did not start"))
        failedModuleNames(consolidation.state) shouldBe Vector(ModuleName("B.test"), ModuleName("a.test"), ModuleName("b.test"))
      }
    }
  }
}
