package org.scalatest.mill.modules

import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.wordspec.AnyWordSpec

final class ModuleStartFailureSpec extends AnyWordSpec with should.Matchers {

  private val module = ModuleName("core.test")

  "A module's start failure" when {
    "attached to the consolidation" should {
      "end the module as failed, holding its message, without a start time" in {
        val consolidation = SelectedModulesConsolidation.start(Nil)
        ModuleStartFailure(module, "Resolution failed").attachTo(consolidation)
        val state = consolidation.state.moduleNamed(module)
        state.map(_.attachments.failures) shouldBe Some(Vector("Resolution failed"))
        state.map(_.failed) shouldBe Some(true)
        state.map(_.complete) shouldBe Some(true)
        state.flatMap(_.duration.startedAt) shouldBe None
      }
    }

    "the module did not run" should {
      "say that another module's failure stopped its tests" in {
        ModuleStartFailure.notRun(module) shouldBe ModuleStartFailure(module, "the tests did not run, because another module failed")
      }
    }
  }
}
