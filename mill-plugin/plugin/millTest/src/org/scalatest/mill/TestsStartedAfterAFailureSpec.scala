package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should

final class TestsStartedAfterAFailureSpec extends AnyFreeSpec with should.Matchers with HaltOnFailureFixture {

  private val coreTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("core.test"), TestClassName("core.LedgerSpec"))

  private val coreTestWhoseDiscoveryRunsOutOfMemory: InMemoryTestModule = coreTest.copy(discoveryError = Some(new OutOfMemoryError("Java heap space")))

  private val orders: TestClassName = TestClassName("api.OrdersSpec")

  private val apiTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("api.test"), orders)

  private val webTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("web.test"), TestClassName("web.PageSpec"))

  "`scalatest/test`, halting on failure," - {
    "if it halts before a module compiles," - {
      "does not start the tests of that module" in {
        withCheckedModules(Seq(coreTest, webTest)) { build =>
          build.failFirstTest(coreTest.name)
          val web = build.selectedModule(webTest.name)
          web.hasCompiled shouldBe false
          build.finish()

          (web.hasCompiled, web.testClassesStarted) shouldBe ((true, Nil))
        }
      }
    }

    "if a test worker takes a test class just before the queues are drained," - {
      "shows the class once, with its results" in {
        withCheckedModules(Seq(coreTest, apiTest)) { build =>
          val worker = build.launchTestWorkers(apiTest.name).head
          worker.start()
          build.failFirstTest(coreTest.name)
          (worker.assignedTestClasses, worker.testClassesStarted) shouldBe ((Set(orders), Nil))
          build.finish()

          build.jsonRoot(jsonReport).moduleNode(apiTest.name).suiteNodes(orders).map(_.hasCompleted) shouldBe Seq(true)
        }
      }
    }

    "if the queues are drained after a test worker is allowed to start, but before it takes a test class," - {
      "does not run a test class in the worker, shows the class as not run, and does not fail the module" in {
        withCheckedModules(Seq(coreTest, apiTest)) { build =>
          val worker = build.launchTestWorkers(apiTest.name).head
          worker.start(beforeFirstTestClass = () => build.failFirstTest(coreTest.name))
          build.finish()

          (worker.hasStarted, worker.testClassesStarted) shouldBe ((true, Nil))
          val apiTestNode = build.jsonRoot(jsonReport).moduleNode(apiTest.name)
          (apiTestNode.suiteNodes(orders).map(_.outcome), apiTestNode.failed) shouldBe ((Seq(Some("notRun")), false))
        }
      }
    }

    "if the task that runs a module's tests throws a fatal error," - {
      "starts the tests of another module" in {
        withCheckedModules(Seq(coreTestWhoseDiscoveryRunsOutOfMemory, webTest)) { build =>
          build.run(build.selectedModule(coreTest.name).testRun)
          build.finish()

          build.selectedModule(webTest.name).testClassesStarted should not be empty
        }
      }

      "does not start the tests of another module after a test has failed" in {
        withCheckedModules(Seq(coreTestWhoseDiscoveryRunsOutOfMemory, apiTest, webTest)) { build =>
          build.run(build.selectedModule(coreTest.name).testRun)
          build.failFirstTest(apiTest.name)
          build.finish()

          build.selectedModule(webTest.name).testClassesStarted shouldBe empty
        }
      }
    }
  }
}
