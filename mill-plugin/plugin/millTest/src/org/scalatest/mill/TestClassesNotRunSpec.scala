package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should

final class TestClassesNotRunSpec extends AnyFreeSpec with should.Matchers with HaltingInMemoryBuild {

  private val ledger: TestClassName = TestClassName("core.LedgerSpec")

  private val statement: TestClassName = TestClassName("core.StatementSpec")

  private val orders: TestClassName = TestClassName("api.OrdersSpec")

  private val refunds: TestClassName = TestClassName("api.RefundsSpec")

  private val coreTest: InMemoryTestModule = moduleOf("core.test", testClassNamed(ledger), testClassNamed(statement))

  private val apiTest: InMemoryTestModule = moduleOf("api.test", testClassNamed(orders), testClassNamed(refunds))

  private val notRun: Seq[Option[String]] = Seq(Some("notRun"))

  private val completed: Seq[Option[String]] = Seq(None)

  private val leftOut: Seq[Option[String]] = Nil

  private def testClassNamed(name: TestClassName): InMemoryTestClass = InMemoryTestClass(name, tests = Seq(TestName("the only test")))

  /** A module with one fork group. */
  private def moduleOf(name: String, testClasses: InMemoryTestClass*): InMemoryTestModule =
    InMemoryTestModule(ModuleName(name), forkGroups = Seq(testClasses))

  private def nodeOf(build: InMemoryBuild, module: InMemoryTestModule): JsonOutputNode = build.jsonRoot(report).moduleNode(module.name)

  /** The outcome of each node that the consolidated output has for the test class. */
  private def outcomesShown(build: InMemoryBuild, module: InMemoryTestModule, testClass: TestClassName): Seq[Option[String]] =
    nodeOf(build, module).suiteNodes(testClass).map(_.outcome)

  private def theOnlyRunShouldBeShownAsFailedByItsWorker(build: InMemoryBuild, module: InMemoryTestModule): Unit =
    nodeOf(build, module).runs.map(run => (run.outcome, run.reason)) shouldBe Seq((Some("aborted"), Some("processFailed")))

  private def failTheRunningTestClass(worker: InMemoryTestWorker): Unit = {
    worker.fail(worker.startNextTest())
    worker.finishTestClass()
  }

  "Once `scalatest/test` has halted on a failure, the consolidated output" - {
    "shows as not run a test class" - {
      "that a test worker recorded as not run before it died" in {
        withHeldTestRunsOf(Seq(coreTest)) { build =>
          val worker = build.startFirstTestClass(coreTest.name)
          worker.eventLog.heldBackDuring {
            failTheRunningTestClass(worker)
            worker.startNextTestClass()
          }
          worker.die()
          build.finish()

          worker.testClassesTaken shouldBe Set(ledger, statement)
          outcomesShown(build, coreTest, statement) shouldBe notRun
          theOnlyRunShouldBeShownAsFailedByItsWorker(build, coreTest)
        }
      }

      "of a test worker that is given its test classes all at once, and did not start" in {
        withHeldTestRunsOf(Seq(coreTest, apiTest.copy(testBatchFrameworkTasks = true))) { build =>
          val worker = build.launchTestWorkers(apiTest.name).head
          build.failFirstTest(coreTest.name)
          build.finish()

          worker.hasStarted shouldBe false
          Seq(orders, refunds).map(outcomesShown(build, apiTest, _)) shouldBe Seq(notRun, notRun)
        }
      }
    }

    "leaves out a test class, and shows the failure of its test worker," - {
      "where the worker took the class and then died, having had no other failure" in {
        withHeldTestRunsOf(Seq(coreTest)) { build =>
          val worker = build.launchTestWorkers(coreTest.name).head
          worker.start()
          worker.die()
          build.finish()

          worker.testClassesTaken shouldBe Set(ledger)
          Seq(ledger, statement).map(outcomesShown(build, coreTest, _)) shouldBe Seq(leftOut, notRun)
          theOnlyRunShouldBeShownAsFailedByItsWorker(build, coreTest)
        }
      }

      "where the worker took the class after a test had failed in it, and then died before it recorded the class" in {
        withHeldTestRunsOf(Seq(coreTest)) { build =>
          val worker = build.startFirstTestClass(coreTest.name)
          worker.eventLog.heldBackDuring {
            failTheRunningTestClass(worker)
            worker.takeNextTestClass()
          }
          worker.die()
          build.finish()

          worker.testClassesTaken shouldBe Set(ledger, statement)
          outcomesShown(build, coreTest, statement) shouldBe leftOut
          theOnlyRunShouldBeShownAsFailedByItsWorker(build, coreTest)
        }
      }

      Seq("takes its test classes one at a time" -> false, "was given its test classes all at once" -> true).foreach { (howItGetsThem, isBatch) =>
        s"where the worker $howItGetsThem, and passed the class over after it had stopped recording" in {
          withHeldTestRunsOf(Seq(coreTest.copy(testBatchFrameworkTasks = isBatch))) { build =>
            val worker = build.startFirstTestClass(coreTest.name)
            worker.stopRecording()
            build.finish()

            (worker.testClassesTaken, worker.testClassesStarted) shouldBe ((Set(ledger, statement), Seq(ledger)))
            outcomesShown(build, coreTest, statement) shouldBe leftOut
            theOnlyRunShouldBeShownAsFailedByItsWorker(build, coreTest)
          }
        }
      }
    }

    "shows only the results of a test class" - {
      "that ran in a wrapper suite, whose class name is the one shown" in {
        val wrapper = TestClassName("api.RetryingSuite")
        val wrappedOrders = testClassNamed(orders).copy(wrapper = Some(wrapper))
        withHeldTestRunsOf(Seq(coreTest, moduleOf("api.test", wrappedOrders))) { build =>
          build.startFirstTestClass(apiTest.name)
          build.failFirstTest(coreTest.name)
          build.finish()

          Seq(orders, wrapper).map(outcomesShown(build, apiTest, _)) shouldBe Seq(leftOut, completed)
        }
      }

      "that two test workers took, of which one had halted and the other ran the class" in {
        withHeldTestRunsOf(Seq(coreTest.copy(jobs = 2))) { build =>
          build.startTestClassInEachWorker(coreTest.name)
          val core = build.selectedModule(coreTest.name)
          val (halting, running) = (core.workerRunning(ledger), core.workerRunning(statement))
          // On Windows both workers' moves of the class's file can succeed. The file is then in only one worker's folder.
          os.move(running.directory / "claim" / statement.value, halting.directory / os.up / "test-classes" / statement.value)
          halting.eventLog.heldBackDuring {
            failTheRunningTestClass(halting)
            halting.startNextTestClass()
          }
          build.finish()

          core.testWorkers.map(_.testClassesTaken) shouldBe Seq(Set(ledger, statement), Set(statement))
          outcomesShown(build, coreTest, statement) shouldBe completed
        }
      }

      "whose file the drain of the queue deletes as a test worker takes the class" in {
        withHeldTestRunsOf(Seq(coreTest, apiTest)) { build =>
          val worker = build.launchTestWorkers(apiTest.name).head
          worker.start()
          // On Windows both the worker's move of the file and its deletion can succeed. The file is then in no folder.
          os.remove(worker.directory / "claim" / orders.value)
          build.failFirstTest(coreTest.name)
          build.finish()

          outcomesShown(build, apiTest, orders) shouldBe completed
        }
      }
    }

    "does not say that no tests matched in a module that has a test class not run, where the arguments filter the tests" in {
      withHeldTestRunsOf(Seq(coreTest, apiTest), testArguments = Seq("--", "-n", "samples.Slow")) { build =>
        build.launchTestWorkers(apiTest.name)
        build.failFirstTest(coreTest.name)
        build.finish()

        nodeOf(build, apiTest).outcome shouldBe None
      }
    }

    "shows a module as failed, and none of its test classes as not run, where the claims of a test worker cannot be read" in {
      withHeldTestRunsOf(Seq(coreTest, apiTest)) { build =>
        val claimLog = build.startFirstTestClass(apiTest.name).directory / "claim.log"
        os.remove(claimLog)
        os.makeDir(claimLog)
        build.failFirstTest(coreTest.name)
        build.finish()

        exactly(1, nodeOf(build, apiTest).failureMessages) should startWith("Could not read which test classes the module's workers took: ")
        Seq(orders, refunds).map(outcomesShown(build, apiTest, _)) shouldBe Seq(completed, leftOut)
      }
    }
  }

  "Not halting on failure, `scalatest/test` does not show as not run a test class that is waiting when its only test worker dies" in {
    InMemoryBuild.within(coreTest) { build =>
      build.startScalatestTest(coreTest.name.value, "-fJ", report.toString)
      build.runChecks()
      build.startFirstTestClass(coreTest.name).die()
      build.finish()

      outcomesShown(build, coreTest, statement) shouldNot contain(Some("notRun"))
    }
  }
}
