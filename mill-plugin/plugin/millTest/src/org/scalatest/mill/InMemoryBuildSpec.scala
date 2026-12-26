package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should

final class InMemoryBuildSpec extends AnyFreeSpec with should.Matchers {

  private val invoice: TestClassName = TestClassName("core.InvoiceSpec")

  private val ledger: TestClassName = TestClassName("core.LedgerSpec")

  private val statement: TestClassName = TestClassName("core.StatementSpec")

  private val coreTest: InMemoryTestModule =
    InMemoryTestModule(
      ModuleName("core.test"),
      forkGroups = Seq(Seq(invoice, ledger, statement).map(InMemoryTestClass(_, Seq("balances", "closes").map(TestName(_)))))
    )

  private val webTest: InMemoryTestModule = coreTest.copy(name = ModuleName("web.test"))

  /** Check the module, then hold the task that runs its tests. */
  private def withHeldTestRunOf[A](module: InMemoryTestModule)(test: InMemoryBuild => A): A =
    InMemoryBuild.within(module) { build =>
      build.startScalatestTest(module.name.value)
      build.runChecks()
      test(build)
    }

  private def withLaunchedWorkersOf[A](module: InMemoryTestModule)(test: InMemorySelectedModule => A): A =
    withHeldTestRunOf(module) { build =>
      val selected = build.selectedModule(module.name)
      build.run(selected.testRun)
      test(selected)
    }

  /** Leave a test worker running, a task held, and an error for the next step to throw. */
  private def leaveAnErrorBeforeTheEnd(build: InMemoryBuild): Unit = {
    build.startScalatestTest(coreTest.name.value, webTest.name.value)
    build.runChecks()
    val core = build.selectedModule(coreTest.name)
    build.run(core.testRun)
    core.testWorkers.foreach(_.start())
    build.threads.start("failing thread") { throw new LinkageError("no such method") }
  }

  "In an in-memory build" - {
    "a module that sets testBatchFrameworkTasks has a worker that is given its test classes all at once" in {
      withLaunchedWorkersOf(coreTest.copy(testBatchFrameworkTasks = true)) { core =>
        core.testWorkers.foreach(_.start())

        core.testWorkers.map(_.testClassesTaken) shouldBe Seq(Set(invoice, ledger, statement))
      }
    }

    "each worker takes only the test classes of its own fork group" in {
      val forkGroups = coreTest.forkGroups.flatten.map(Seq(_))
      withLaunchedWorkersOf(coreTest.copy(forkGroups = forkGroups)) { core =>
        core.testWorkers.foreach(_.start())

        core.testWorkers.map(worker => (worker.worker.forkGroup.position, worker.testClassesTaken)) shouldBe
          Seq((0, Set(invoice)), (1, Set(ledger)), (2, Set(statement)))
      }
    }

    "`scalatest/test` reports a test that a worker fails as failed, and each test left to `finish` as succeeded" in {
      withHeldTestRunOf(coreTest) { build =>
        val worker = build.startFirstTestClass(coreTest.name)
        val balances = worker.startNextTest()
        worker.startNextTest()
        worker.fail(balances)
        val run = build.finish()

        run.result shouldBe Left("scalatest/test: The tests of core.test failed")
        run.stdoutWithoutColourOrIndent should contain("- balances *** FAILED ***")
        run.stdoutWithoutColourOrIndent.last shouldBe
          "Suites: 3 of 3 completed, 0 aborted. Tests: 6 of 6 run: succeeded 5, failed 1, canceled 0, ignored 0, pending 0"
      }
    }

    "a test that a worker ends as pending is pending in the consolidated output" in {
      withHeldTestRunOf(coreTest) { build =>
        val worker = build.startFirstTestClass(coreTest.name)
        worker.pend(worker.startNextTest())

        build.finish().stdoutWithoutColourOrIndent should contain("- balances (pending)")
      }
    }

    "an error on one thread as the build closes is thrown, and every thread still ends" in {
      var threads = Option.empty[SteppedThreads]

      the[LinkageError] thrownBy InMemoryBuild.within(coreTest, webTest) { build =>
        threads = Some(build.threads)
        leaveAnErrorBeforeTheEnd(build)
      } should have message "no such method"
      threads.map(_.haveEnded) shouldBe Some(true)
    }

    "the test's own failure is thrown, with a fatal error of closing the build as suppressed" in {
      val thrown = the[IllegalStateException] thrownBy InMemoryBuild.within(coreTest, webTest) { build =>
        leaveAnErrorBeforeTheEnd(build)
        throw new IllegalStateException("the test failed")
      }

      thrown should have message "the test failed"
      thrown.getSuppressed.map(_.getMessage) shouldBe Array("no such method")
    }
  }
}
