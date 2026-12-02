package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ModuleRunSpec extends AnyWordSpec with should.Matchers {

  private def moduleRunOfCoreTest: ModuleRun[Unit] =
    new ModuleRun(RunnableModule((), ModuleName("core.test"), RunArguments.from(Nil, Nil), TestCommandUnderTest.modulesFolder.resolve("core.test")))

  "A module run" when {
    "its body throws" should {
      "rethrow what the body threw" in {
        val thrown = new IllegalStateException("core.test's tests broke")
        the[IllegalStateException] thrownBy moduleRunOfCoreTest.enter(throw thrown) should be theSameInstanceAs thrown
      }
    }

    "entered a second time" should {
      "refuse, without running the body" in {
        val moduleRun = moduleRunOfCoreTest
        moduleRun.enter(())
        var ranAgain = false
        an[IllegalStateException] should be thrownBy moduleRun.enter { ranAgain = true }
        ranAgain shouldBe false
      }
    }
  }
}
