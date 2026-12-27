package org.scalatest.mill

import java.nio.charset.StandardCharsets
import org.scalatest.Assertion
import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.output.RunnerOutputCapture
import org.scalatest.mill.workers.ForkGroupLabel
import org.scalatest.mill.workers.ForkGroupWork
import org.scalatest.mill.workers.ScalaTestWorker
import org.scalatest.mill.workers.TaskDrain
import org.scalatest.mill.workers.WorkPlan
import org.scalatest.mill.workers.WorkerExit
import org.scalatest.mill.workers.WorkerProvider
import scala.concurrent.Future
import scala.util.Success

final class InMemoryWorkerProviderSpec extends AnyFreeSpec with should.Matchers {

  private type ProviderOf = (WorkPlan, os.Path, InMemoryWorkerProvider.NewWorker) => WorkerProvider

  private val invoice: TestClassName = TestClassName("core.InvoiceSpec")

  private val ledger: TestClassName = TestClassName("core.LedgerSpec")

  private val statement: TestClassName = TestClassName("core.StatementSpec")

  private def queue(jobs: Int): ProviderOf = new InMemoryWorkerProvider.Queue(_, _, jobs, _)

  private val batch: ProviderOf = (_, moduleDirectory, newWorker) => new InMemoryWorkerProvider.Batch(moduleDirectory, newWorker)

  private def withLaunchedWorkers[A](providerOf: ProviderOf, forkGroups: Seq[TestClassName]*)(test: (os.Path, Seq[InMemoryTestWorker]) => A): A =
    TemporaryFolder.within("in-memory-worker-provider") { moduleDirectory =>
      val threads = new SteppedThreads
      val module = SelectedModulesConsolidation.start(Nil).module(ModuleName("core.test"))
      var workers = Vector.empty[InMemoryTestWorker]
      val plan = WorkPlan(forkGroups.zipWithIndex.map { (testClasses, position) =>
        val folder = if (forkGroups.size == 1) os.sub else os.sub / s"group-$position"
        ForkGroupWork(ForkGroup.at(position), ForkGroupLabel.of(position, forkGroups.size), folder, testClasses)
      })
      val provider = providerOf(
        plan,
        moduleDirectory,
        (id, directory, source) => {
          workers :+= new InMemoryTestWorker(id, directory, source, InMemoryTestClass(_, tests = Nil), haltsOnFailure = false, threads, onExit = () => ())
          workers.last
        }
      )
      plan.forkGroups.foreach(provider.workersFor)
      workers.foreach { worker =>
        val reader = worker.eventLog.reader(() => module.addRun(Some(worker.worker)), hasExited = () => worker.hasExited)
        ScalaTestWorker.start(module, worker.worker, reader, newOutput, mayStart = () => true)(launch(worker, _))
      }
      try {
        test(moduleDirectory, workers)
      } finally {
        workers.filterNot(_.hasExited).foreach(_.exitNow())
      }
    }

  private def launch(worker: InMemoryTestWorker, tryStart: () => Boolean): Future[WorkerExit] =
    worker.launch(worker.directory / "event-log.jsonl", newOutput, tryStart)

  private def newOutput: RunnerOutputCapture = new RunnerOutputCapture(StandardCharsets.UTF_8)

  private def aRefusedWorkerShouldTakeNoTestClass(providerOf: ProviderOf): Assertion =
    withLaunchedWorkers(providerOf, Seq(ledger)) { (_, workers) =>
      val worker = workers.head
      val exit = launch(worker, tryStart = () => false)

      worker.start() shouldBe false
      (exit.value, worker.testClassesTaken) shouldBe ((Some(Success(WorkerExit.NotStarted)), Set.empty))
    }

  "The workers of a queue" - {
    "each take one test class at a time, leaving the others in the queue" in {
      withLaunchedWorkers(queue(jobs = 2), Seq(invoice, ledger, statement)) { (moduleDirectory, workers) =>
        workers.foreach(_.start())
        workers.head.startNextTestClass()

        workers.map(_.testClassesTaken) shouldBe Seq(Set(invoice), Set(ledger))
        workers.map(_.testClassesStarted) shouldBe Seq(Seq(invoice), Nil)
        os.list(moduleDirectory / "test-classes").map(_.last) shouldBe Seq(statement.value)
      }
    }

    "log the claim of their first test class only as they come to it, and of each later one as they take it" in {
      withLaunchedWorkers(queue(jobs = 1), Seq(invoice, ledger)) { (_, workers) =>
        val worker = workers.head
        def claimsLogged: Seq[String] = os.read.lines(worker.directory / "claim.log").map(_.split(' ').take(2).mkString(" "))
        worker.start()
        claimsLogged shouldBe empty
        worker.startNextTestClass()
        claimsLogged shouldBe Seq("CLAIM core.InvoiceSpec")
        worker.finishTestClass()
        worker.takeNextTestClass()

        claimsLogged shouldBe Seq("CLAIM core.InvoiceSpec", "CLAIM core.LedgerSpec")
      }
    }

    "find no further test class once the queue is drained" in {
      withLaunchedWorkers(queue(jobs = 1), Seq(invoice, ledger)) { (moduleDirectory, workers) =>
        val worker = workers.head
        worker.start()
        worker.startNextTestClass()
        worker.finishTestClass()
        new TaskDrain().drain(moduleDirectory)

        (worker.startNextTestClass(), worker.testClassesTaken) shouldBe ((false, Set(invoice)))
      }
    }

    "do not start where the queue is empty, except for the fork group's first worker" in {
      withLaunchedWorkers(queue(jobs = 2), Seq(invoice, ledger)) { (moduleDirectory, workers) =>
        new TaskDrain().drain(moduleDirectory)

        workers.map(_.start()) shouldBe Seq(true, false)
      }
    }

    "number at most one for each test class, and have a folder each" in {
      withLaunchedWorkers(queue(jobs = 3), Seq(invoice, ledger)) { (moduleDirectory, workers) =>
        workers.map(_.directory) shouldBe Seq(moduleDirectory / "worker-0", moduleDirectory / "worker-1")
      }
    }

    "have a folder inside their fork group's where each of several fork groups has one test class" in {
      withLaunchedWorkers(queue(jobs = 2), Seq(invoice), Seq(ledger)) { (moduleDirectory, workers) =>
        workers.map(_.directory) shouldBe Seq(moduleDirectory / "group-0" / "worker-0", moduleDirectory / "group-1" / "worker-0")
      }
    }

    "have the fork group's own folder where the module has one test class" in {
      withLaunchedWorkers(queue(jobs = 2), Seq(ledger)) { (moduleDirectory, workers) =>
        workers.foreach(_.start())

        workers.map(_.directory) shouldBe Seq(moduleDirectory)
        os.list(moduleDirectory / "claim").map(_.last) shouldBe Seq(ledger.value)
      }
    }
  }

  "The worker of a batch takes every test class as it starts" in {
    withLaunchedWorkers(batch, Seq(invoice, ledger)) { (moduleDirectory, workers) =>
      val worker = workers.head
      worker.testClassesTaken shouldBe empty
      worker.start()

      worker.testClassesTaken shouldBe Set(invoice, ledger)
      os.exists(moduleDirectory / "test-classes") shouldBe false
      worker.runToEnd()
      worker.testClassesStarted shouldBe Seq(invoice, ledger)
    }
  }

  "A worker that is refused its start exits as not started, and takes no test class from" - {
    "a queue" in {
      aRefusedWorkerShouldTakeNoTestClass(queue(jobs = 1))
    }

    "a batch" in {
      aRefusedWorkerShouldTakeNoTestClass(batch)
    }
  }
}
