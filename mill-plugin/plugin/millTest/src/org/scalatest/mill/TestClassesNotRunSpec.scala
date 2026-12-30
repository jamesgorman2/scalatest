package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should

final class TestClassesNotRunSpec extends AnyFreeSpec with should.Matchers with HaltOnFailureFixture {

  private val ledger: TestClassName = TestClassName("core.LedgerSpec")

  private val statement: TestClassName = TestClassName("core.StatementSpec")

  private val orders: TestClassName = TestClassName("api.OrdersSpec")

  private val refunds: TestClassName = TestClassName("api.RefundsSpec")

  private val coreTest: InMemoryTestModule = moduleOf("core.test", classWithOneTest(ledger), classWithOneTest(statement))

  private val apiTest: InMemoryTestModule = moduleOf("api.test", classWithOneTest(orders), classWithOneTest(refunds))

  private val notRun: Seq[Option[String]] = Seq(Some("notRun"))

  private val completed: Seq[Option[String]] = Seq(None)

  private val notShown: Seq[Option[String]] = Nil

  private def classWithOneTest(name: TestClassName): InMemoryTestClass = InMemoryTestClass(name, tests = Seq(TestName("the only test")))

  private def moduleOf(name: String, testClasses: InMemoryTestClass*): InMemoryTestModule =
    InMemoryTestModule(ModuleName(name), forkGroups = Seq(testClasses))

  private def moduleNode(build: InMemoryBuild, module: InMemoryTestModule): JsonOutputNode = build.jsonRoot(jsonReport).moduleNode(module.name)

  private def outcomesShown(build: InMemoryBuild, module: InMemoryTestModule, testClass: TestClassName): Seq[Option[String]] =
    moduleNode(build, module).suiteNodes(testClass).map(_.outcome)

  private def theOnlyRunShouldShowThatItsWorkerFailed(build: InMemoryBuild, module: InMemoryTestModule): Unit =
    moduleNode(build, module).runs.map(run => (run.outcome, run.reason)) shouldBe Seq((Some("aborted"), Some("processFailed")))

  private def failTheRunningTestClass(worker: InMemoryTestWorker): Unit = {
    worker.fail(worker.startNextTest())
    worker.finishTestClass()
  }

  "After `scalatest/test` has halted on a failure, the consolidated output" - {
    "shows a test class as not run" - {
      "if a test worker recorded the class as not run and then died" in {
        withCheckedModules(Seq(coreTest)) { build =>
          val worker = build.startFirstTestClass(coreTest.name)
          worker.eventLog.withReaderPaused {
            failTheRunningTestClass(worker)
            worker.startNextTestClass()
          }
          worker.die()
          build.finish()

          worker.assignedTestClasses shouldBe Set(ledger, statement)
          outcomesShown(build, coreTest, statement) shouldBe notRun
          theOnlyRunShouldShowThatItsWorkerFailed(build, coreTest)
        }
      }

      "if its test worker did not start, and would have received all its test classes at once" in {
        withCheckedModules(Seq(coreTest, apiTest.copy(testBatchFrameworkTasks = true))) { build =>
          val worker = build.launchTestWorkers(apiTest.name).head
          build.failFirstTest(coreTest.name)
          build.finish()

          worker.hasStarted shouldBe false
          Seq(orders, refunds).map(outcomesShown(build, apiTest, _)) shouldBe Seq(notRun, notRun)
        }
      }
    }

    "does not show a test class, but shows the failure of its test worker," - {
      "if the worker took the class and then died, without an earlier failure" in {
        withCheckedModules(Seq(coreTest)) { build =>
          val worker = build.launchTestWorkers(coreTest.name).head
          worker.start()
          worker.die()
          build.finish()

          worker.assignedTestClasses shouldBe Set(ledger)
          Seq(ledger, statement).map(outcomesShown(build, coreTest, _)) shouldBe Seq(notShown, notRun)
          theOnlyRunShouldShowThatItsWorkerFailed(build, coreTest)
        }
      }

      "if the worker had a failure, took the class, and died before it recorded the class as not run" in {
        withCheckedModules(Seq(coreTest)) { build =>
          val worker = build.startFirstTestClass(coreTest.name)
          worker.eventLog.withReaderPaused {
            failTheRunningTestClass(worker)
            worker.takeNextTestClass()
          }
          worker.die()
          build.finish()

          worker.assignedTestClasses shouldBe Set(ledger, statement)
          outcomesShown(build, coreTest, statement) shouldBe notShown
          theOnlyRunShouldShowThatItsWorkerFailed(build, coreTest)
        }
      }

      Seq("takes its test classes one at a time" -> false, "received all its test classes at once" -> true).foreach { (howItGetsClasses, isBatch) =>
        s"if the worker $howItGetsClasses, and did not start the class because it had stopped recording" in {
          withCheckedModules(Seq(coreTest.copy(testBatchFrameworkTasks = isBatch))) { build =>
            val worker = build.startFirstTestClass(coreTest.name)
            worker.stopRecording()
            build.finish()

            (worker.assignedTestClasses, worker.testClassesStarted) shouldBe ((Set(ledger, statement), Seq(ledger)))
            outcomesShown(build, coreTest, statement) shouldBe notShown
            theOnlyRunShouldShowThatItsWorkerFailed(build, coreTest)
          }
        }
      }
    }

    "shows only the results of a test class" - {
      "that ran in a wrapper suite, under the class name of the wrapper suite" in {
        val wrapper = TestClassName("api.RetryingSuite")
        val wrappedOrders = classWithOneTest(orders).copy(wrapper = Some(wrapper))
        withCheckedModules(Seq(coreTest, moduleOf("api.test", wrappedOrders))) { build =>
          build.startFirstTestClass(apiTest.name)
          build.failFirstTest(coreTest.name)
          build.finish()

          Seq(orders, wrapper).map(outcomesShown(build, apiTest, _)) shouldBe Seq(notShown, completed)
        }
      }

      "that two test workers took, if one of them had halted and the other ran the class" in {
        withCheckedModules(Seq(coreTest.copy(jobs = 2))) { build =>
          build.startTestClassInEachWorker(coreTest.name)
          val core = build.selectedModule(coreTest.name)
          val (halting, running) = (core.workerRunning(ledger), core.workerRunning(statement))
          // On Windows, two workers can both succeed in moving the file of the same class. The file is then in the folder of
          // only one of them.
          os.move(running.directory / "claim" / statement.value, halting.directory / os.up / "test-classes" / statement.value)
          halting.eventLog.withReaderPaused {
            failTheRunningTestClass(halting)
            halting.startNextTestClass()
          }
          build.finish()

          core.testWorkers.map(_.assignedTestClasses) shouldBe Seq(Set(ledger, statement), Set(statement))
          outcomesShown(build, coreTest, statement) shouldBe completed
        }
      }

      "whose file was deleted from the queue while a test worker was taking the class" in {
        withCheckedModules(Seq(coreTest, apiTest)) { build =>
          val worker = build.launchTestWorkers(apiTest.name).head
          worker.start()
          // On Windows, a worker can succeed in moving the file while the drain also succeeds in deleting it. The file is then
          // not in any folder.
          os.remove(worker.directory / "claim" / orders.value)
          build.failFirstTest(coreTest.name)
          build.finish()

          outcomesShown(build, apiTest, orders) shouldBe completed
        }
      }
    }

    "does not show that no tests matched, if a module has a test class that is not run and the arguments filter the tests" in {
      withCheckedModules(Seq(coreTest, apiTest), testArguments = Seq("--", "-n", "samples.Slow")) { build =>
        build.launchTestWorkers(apiTest.name)
        build.failFirstTest(coreTest.name)
        build.finish()

        moduleNode(build, apiTest).outcome shouldBe None
      }
    }

    "shows a module as failed, but does not show any of its test classes as not run, if the claims of a test worker cannot be read" in {
      withCheckedModules(Seq(coreTest, apiTest)) { build =>
        val claimLog = build.startFirstTestClass(apiTest.name).directory / "claim.log"
        os.remove(claimLog)
        os.makeDir(claimLog)
        build.failFirstTest(coreTest.name)
        build.finish()

        exactly(1, moduleNode(build, apiTest).failureMessages) should startWith("Could not find out which test classes did not run: ")
        Seq(orders, refunds).map(outcomesShown(build, apiTest, _)) shouldBe Seq(completed, notShown)
      }
    }
  }

  "Without `--halt-on-failure`, a waiting test class is not shown as not run after its module's only test worker dies" in {
    InMemoryBuild.within(coreTest) { build =>
      build.startScalatestTest(coreTest.name.value, "-fJ", jsonReport.toString)
      build.runChecks()
      build.startFirstTestClass(coreTest.name).die()
      build.finish()

      outcomesShown(build, coreTest, statement) shouldNot contain(Some("notRun"))
    }
  }
}
