package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should

final class TestsStartedAfterAFailureSpec extends AnyFreeSpec with should.Matchers {

  private val coreTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("core.test"), TestClassName("core.LedgerSpec"))

  private val coreTestWhoseDiscoveryRunsOutOfMemory: InMemoryTestModule = coreTest.copy(discoveryError = Some(new OutOfMemoryError("Java heap space")))

  private val orders: TestClassName = TestClassName("api.OrdersSpec")

  private val apiTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("api.test"), orders)

  private val report: os.SubPath = os.sub / "report.json"

  private val webTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("web.test"), TestClassName("web.PageSpec"))

  /** Check the modules, then hold the task that runs each one's tests. */
  private def withHeldTestRunsOf[A](modules: InMemoryTestModule*)(test: InMemoryBuild => A): A =
    InMemoryBuild.within(modules*) { build =>
      build.startScalatestTestHaltingOnFailure(modules.map(_.name.value) ++ Seq("-fJ", report.toString)*)
      build.runChecks()
      test(build)
    }

  private def apiTestNodeIn(build: InMemoryBuild): JsonOutputNode = JsonOutputRoot.read(build.textOf(report)).moduleNode(apiTest.name)

  "`scalatest/test`, halting on failure," - {
    "where it has halted before a module compiles" - {
      "does not start that module's tests" in {
        withHeldTestRunsOf(coreTest, webTest) { build =>
          build.failFirstTest(coreTest.name)
          val web = build.selectedModule(webTest.name)
          web.hasCompiled shouldBe false
          build.finish()

          (web.hasCompiled, web.testClassesStarted) shouldBe ((true, Nil))
        }
      }
    }

    "where a test worker takes a test class just before the queues are drained" - {
      "shows the class with its results" in {
        withHeldTestRunsOf(coreTest, apiTest) { build =>
          val worker = build.launchTestWorkers(apiTest.name).head
          worker.start()
          build.failFirstTest(coreTest.name)
          (worker.testClassesTaken, worker.testClassesStarted) shouldBe ((Set(orders), Nil))
          build.finish()

          apiTestNodeIn(build).suiteNode(orders).hasCompleted shouldBe true
        }
      }
    }

    "where the queues are drained after a test worker is allowed to start, and before it takes a test class" - {
      "runs no test class in the worker, and does not fail its run" in {
        withHeldTestRunsOf(coreTest, apiTest) { build =>
          val worker = build.launchTestWorkers(apiTest.name).head
          worker.start(beforeFirstTake = () => build.failFirstTest(coreTest.name))
          build.finish()

          (worker.hasStarted, worker.testClassesStarted) shouldBe ((true, Nil))
          apiTestNodeIn(build).runs.map(_.failed) shouldBe Seq(false)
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
          build.failFirstTest(apiTest.name)
          build.finish()

          build.selectedModule(webTest.name).testClassesStarted shouldBe empty
        }
      }
    }
  }
}
