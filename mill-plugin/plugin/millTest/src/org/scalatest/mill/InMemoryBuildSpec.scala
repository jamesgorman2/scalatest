package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.mill.workers.TaskDrain
import org.scalatest.wordspec.AnyWordSpec

final class InMemoryBuildSpec extends AnyWordSpec with should.Matchers {

  private val invoice: TestClassName = TestClassName("core.InvoiceSpec")

  private val ledger: TestClassName = TestClassName("core.LedgerSpec")

  private val statement: TestClassName = TestClassName("core.StatementSpec")

  private val coreTest: InMemoryTestModule =
    InMemoryTestModule(ModuleName("core.test"), forkGroups = Seq(Seq(invoice, ledger, statement).map(InMemoryTestClass(_, Seq("balances", "closes")))))

  /** Run `scalatest/test` on the module until its test workers are launched. */
  private def withLaunchedWorkersOf[A](module: InMemoryTestModule)(test: (InMemoryBuild, InMemorySelectedModule) => A): A =
    InMemoryBuild.within(module) { build =>
      build.startScalatestTest(module.name.value)
      build.runChecks()
      val selected = build.selectedModule(module.name.value)
      build.run(selected.testRun)
      test(build, selected)
    }

  "The test workers of a module's queue" should {
    "each take one test class at a time, leaving the others in the queue" in {
      withLaunchedWorkersOf(coreTest.copy(jobs = 2)) { (_, core) =>
        val Seq(first, second) = core.testWorkers: @unchecked
        first.start()
        second.start()
        first.startNextTestClass()

        core.testWorkers.map(_.testClassesTaken) shouldBe Seq(Set(invoice), Set(ledger))
        core.testClassesStarted shouldBe Seq(invoice)
        os.list(core.directory / "test-classes").map(_.last) shouldBe Seq(statement.value)
      }
    }

    "find no further test class once the module is drained" in {
      withLaunchedWorkersOf(coreTest) { (_, core) =>
        val worker = core.testWorkers.head
        worker.start()
        worker.startNextTestClass()
        worker.finishTestClass()
        new TaskDrain().drain(core.directory) shouldBe true

        worker.startNextTestClass() shouldBe false
        worker.testClassesTaken shouldBe Set(invoice)
      }
    }

    "not start where every test class is taken, except for the fork group's first worker" in {
      withLaunchedWorkersOf(coreTest.copy(jobs = 2)) { (_, core) =>
        new TaskDrain().drain(core.directory) shouldBe true

        core.testWorkers.map(_.start()) shouldBe Seq(true, false)
      }
    }
  }

  "The test worker of a module that sets testBatchFrameworkTasks" should {
    "take every test class of its fork group as it starts" in {
      withLaunchedWorkersOf(coreTest.copy(testBatchFrameworkTasks = true)) { (_, core) =>
        val worker = core.testWorkers.head
        worker.testClassesTaken shouldBe empty
        worker.start()

        worker.testClassesTaken shouldBe Set(invoice, ledger, statement)
        os.exists(core.directory / "test-classes") shouldBe false
        worker.runToEnd()
        worker.testClassesStarted shouldBe Seq(invoice, ledger, statement)
      }
    }
  }

  "A module of several fork groups" should {
    "have the workers of each fork group take only that group's test classes" in {
      val forkGroups = coreTest.forkGroups.flatten.map(Seq(_))
      withLaunchedWorkersOf(coreTest.copy(forkGroups = forkGroups)) { (_, core) =>
        core.testWorkers.foreach(_.start())

        core.testWorkers.map(worker => (worker.worker.forkGroup.position, worker.testClassesTaken)) shouldBe
          Seq((0, Set(invoice)), (1, Set(ledger)), (2, Set(statement)))
      }
    }
  }

  "`scalatest/test` in an in-memory build" should {
    "give the results of the tests as the test ended them" in {
      withLaunchedWorkersOf(coreTest) { (build, core) =>
        val worker = core.testWorkers.head
        worker.start()
        worker.startNextTestClass()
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
  }
}
