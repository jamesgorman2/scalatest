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

  private def withLaunchedWorkersOf[A](module: InMemoryTestModule)(test: (InMemoryBuild, InMemorySelectedModule) => A): A =
    InMemoryBuild.within(module) { build =>
      build.startScalatestTest(module.name.value)
      build.runChecks()
      val selected = build.selectedModule(module.name)
      build.run(selected.testRun)
      test(build, selected)
    }

  "In an in-memory build" - {
    "a module that sets testBatchFrameworkTasks has a worker that is given its test classes all at once" in {
      withLaunchedWorkersOf(coreTest.copy(testBatchFrameworkTasks = true)) { (_, core) =>
        core.testWorkers.foreach(_.start())

        core.testWorkers.map(_.testClassesTaken) shouldBe Seq(Set(invoice, ledger, statement))
      }
    }

    "the workers of each of a module's fork groups take only that group's test classes" in {
      val forkGroups = coreTest.forkGroups.flatten.map(Seq(_))
      withLaunchedWorkersOf(coreTest.copy(forkGroups = forkGroups)) { (_, core) =>
        core.testWorkers.foreach(_.start())

        core.testWorkers.map(worker => (worker.worker.forkGroup.position, worker.testClassesTaken)) shouldBe
          Seq((0, Set(invoice)), (1, Set(ledger)), (2, Set(statement)))
      }
    }

    "`scalatest/test` gives the results of the tests as the test ended them" in {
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
