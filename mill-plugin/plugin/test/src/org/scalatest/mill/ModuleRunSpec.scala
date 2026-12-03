package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ModuleRunSpec extends AnyWordSpec with should.Matchers {

  private def moduleRunOfCoreTest(gate: ModuleRunGate = new ModuleRunGate): ModuleRun[Unit] =
    new ModuleRun(RunnableModule((), ModuleName("core.test"), RunArguments.from(Nil, Nil), TestCommandUnderTest.modulesFolder.resolve("core.test")), gate)

  private def closedGate: ModuleRunGate = {
    val gate = new ModuleRunGate
    gate.close()
    gate
  }

  "A module run" when {
    "its body throws" should {
      "rethrow what the body threw" in {
        val thrown = new IllegalStateException("core.test's tests broke")
        the[IllegalStateException] thrownBy moduleRunOfCoreTest().enter(throw thrown) should be theSameInstanceAs thrown
      }
    }

    "entered a second time" should {
      "throw without running the body" in {
        val moduleRun = moduleRunOfCoreTest()
        moduleRun.enter(())
        var ranAgain = false
        an[IllegalStateException] should be thrownBy moduleRun.enter { ranAgain = true }
        ranAgain shouldBe false
      }
    }

    "entered once its gate is closed" should {
      "not run the body" in {
        var ran = false
        moduleRunOfCoreTest(closedGate).enter { ran = true }
        ran shouldBe false
      }

      "stay not entered" in {
        val moduleRun = moduleRunOfCoreTest(closedGate)
        moduleRun.enter(())
        moduleRun.state shouldBe ModuleRun.State.NotEntered
      }
    }
  }
}
