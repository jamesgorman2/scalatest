package org.scalatest.mill

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ScenarioBuildSpec extends AnyWordSpec with should.Matchers {

  "A ScenarioBuild" when {
    "a test module's compile is set to fail after a command has compiled the module" should {
      "fail the module in the next command" in {
        TemporaryFolder.within("scalatest-mill-") { workspace =>
          val build = new ScenarioBuild(workspace)
          build.addTestModule("core.test", ScenarioTestModule(suites = Seq(SampleSuite("StackSuite", Seq(SampleTest("pushes"))))))
          build.scalatestTest("core.test").result shouldBe Right(())

          build.changeTestModule("core.test")(_.copy(compileFailure = Some("Compilation failed")))
          build.scalatestTest("core.test").result shouldBe Left("scalatest/test: The tests of core.test failed")
        }
      }
    }
  }
}
