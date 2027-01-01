package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.output.ProgressOutput

final class ProgressOutputWithAModuleThatDoesNotCompileSpec extends AnyFreeSpec with should.Matchers {

  private val coreTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("core.test"), TestClassName("core.LedgerSpec"))

  private val appTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("app.test"), TestClassName("app.OrdersSpec"))

  "If one of two modules does not compile, both numbers expected keep their `+` until the tests of the other module have ended" in {
    InMemoryBuild.within(coreTest, appTest) { build =>
      build.startScalatestTest("core.test", "app.test", "-oPw")
      build.runChecks()
      build.fail(build.selectedModule(appTest.name).compile, "Compilation failed")
      val worker = build.startFirstTestClass(coreTest.name)
      worker.finishTestClass()
      build.tickScheduler.advance(ProgressOutput.shortestGap)
      build.stdoutLines.last shouldBe "Suites: 1/1+: 1 succeeded. Tests: 2/2+: 2 succeeded"

      build.finish()
      build.stdoutLines.last shouldBe "Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded"
    }
  }
}
