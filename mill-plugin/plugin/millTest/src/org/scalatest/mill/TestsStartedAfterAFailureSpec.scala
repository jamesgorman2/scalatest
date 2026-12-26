package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should

final class TestsStartedAfterAFailureSpec extends AnyFreeSpec with should.Matchers {

  private val coreTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("core.test"), TestClassName("core.LedgerSpec"))

  private val coreTestWhoseDiscoveryRunsOutOfMemory: InMemoryTestModule = coreTest.copy(discoveryError = Some(new OutOfMemoryError("Java heap space")))

  private val apiTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("api.test"), TestClassName("api.OrdersSpec"))

  private val webTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("web.test"), TestClassName("web.PageSpec"))

  /** Check the modules, then hold the task that runs each one's tests. */
  private def withHeldTestRunsOf[A](modules: InMemoryTestModule*)(test: InMemoryBuild => A): A =
    InMemoryBuild.within(modules*) { build =>
      build.startScalatestTestHaltingOnFailure(modules.map(_.name.value)*)
      build.runChecks()
      test(build)
    }

  private def failATestOf(build: InMemoryBuild, module: InMemoryTestModule): Unit = {
    val worker = build.startFirstTestClass(module.name)
    worker.fail(worker.startNextTest())
  }

  "`scalatest/test`, halting on failure," - {
    "where a module compiles once it has halted" - {
      "does not start that module's tests" in {
        withHeldTestRunsOf(coreTest, webTest) { build =>
          failATestOf(build, coreTest)
          val web = build.selectedModule(webTest.name)
          web.hasCompiled shouldBe false
          build.finish()

          (web.hasCompiled, web.testClassesStarted) shouldBe ((true, Nil))
        }
      }
    }

    "where the task that runs a module's tests throws a fatal error" - {
      "starts the tests of another module" in {
        withHeldTestRunsOf(coreTestWhoseDiscoveryRunsOutOfMemory, webTest) { build =>
          build.run(build.selectedModule(coreTest.name).testRun)
          build.finish()

          build.selectedModule(webTest.name).testClassesStarted should not be empty
        }
      }

      "does not start the tests of another module once a test has failed" in {
        withHeldTestRunsOf(coreTestWhoseDiscoveryRunsOutOfMemory, apiTest, webTest) { build =>
          build.run(build.selectedModule(coreTest.name).testRun)
          failATestOf(build, apiTest)
          build.finish()

          build.selectedModule(webTest.name).testClassesStarted shouldBe empty
        }
      }
    }
  }
}
