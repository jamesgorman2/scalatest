package org.scalatest.mill

import java.nio.charset.StandardCharsets
import org.scalatest.Assertion
import org.scalatest.consolidation.ForkGroup
import org.scalatest.events.TestClassName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.output.RunnerOutputCapture
import org.scalatest.mill.workers.ForkGroupLabel
import org.scalatest.mill.workers.ForkGroupWork
import org.scalatest.mill.workers.TaskDrain
import org.scalatest.mill.workers.WorkPlan
import org.scalatest.mill.workers.WorkerExit
import org.scalatest.mill.workers.WorkerProvider
import scala.util.Success

final class InMemoryWorkerProviderSpec extends AnyFreeSpec with should.Matchers {

  private type ProviderOf = (WorkPlan, os.Path, InMemoryWorkerProvider.NewWorker) => WorkerProvider

  private val invoice: TestClassName = TestClassName("core.InvoiceSpec")

  private val ledger: TestClassName = TestClassName("core.LedgerSpec")

  private val statement: TestClassName = TestClassName("core.StatementSpec")

  private def queue(jobs: Int): ProviderOf = new InMemoryWorkerProvider.Queue(_, _, jobs, _)

  private val batch: ProviderOf = (_, moduleDirectory, newWorker) => new InMemoryWorkerProvider.Batch(moduleDirectory, newWorker)

  /** Provide the workers of a module with one fork group. Give the test the module's folder, and each worker with its source. */
  private def withWorkers[A](providerOf: ProviderOf, testClasses: TestClassName*)(test: (os.Path, Seq[(InMemoryTestWorker, TestClassSource)]) => A): A =
    TemporaryFolder.within("in-memory-worker-provider") { moduleDirectory =>
      val threads = new SteppedThreads
      var workers = Vector.empty[(InMemoryTestWorker, TestClassSource)]
      val work = ForkGroupWork(ForkGroup.at(0), ForkGroupLabel.of(0, 1), os.sub, testClasses)
      providerOf(
        WorkPlan(Seq(work)),
        moduleDirectory,
        (id, directory, source) => {
          val worker = new InMemoryTestWorker(id, directory, source, testsOf = _ => Nil, threads, onExit = () => ())
          workers :+= (worker, source)
          worker
        }
      ).workersFor(work)
      test(moduleDirectory, workers)
    }

  private def aRefusedWorkerShouldTakeNoTestClass(providerOf: ProviderOf): Assertion =
    withWorkers(providerOf, ledger) { (_, workers) =>
      val (worker, _) = workers.head
      val exit = worker.launch(worker.directory / "event-log.jsonl", new RunnerOutputCapture(StandardCharsets.UTF_8), tryStart = () => false)

      worker.start() shouldBe false
      (exit.value, worker.testClassesTaken) shouldBe ((Some(Success(WorkerExit.NotStarted)), Set.empty))
    }

  "The workers of a queue" - {
    "each take one test class at a time, leaving the others in the queue" in {
      withWorkers(queue(jobs = 2), invoice, ledger, statement) { (moduleDirectory, workers) =>
        val sources = workers.map(_._2)
        sources.map(_.takeFirst()) shouldBe Seq(true, true)

        sources.map(_.taken) shouldBe Seq(Set(invoice), Set(ledger))
        sources.head.takeNext() shouldBe Some(invoice)
        os.list(moduleDirectory / "test-classes").map(_.last) shouldBe Seq(statement.value)
      }
    }

    "find no further test class once the module is drained" in {
      withWorkers(queue(jobs = 1), invoice, ledger) { (moduleDirectory, workers) =>
        val (_, source) = workers.head
        source.takeFirst()
        source.takeNext()
        new TaskDrain().drain(moduleDirectory) shouldBe true

        (source.takeNext(), source.taken) shouldBe ((None, Set(invoice)))
      }
    }

    "do not start where every test class is taken, except for the fork group's first worker" in {
      withWorkers(queue(jobs = 2), invoice, ledger) { (moduleDirectory, workers) =>
        new TaskDrain().drain(moduleDirectory) shouldBe true

        workers.map((_, source) => source.takeFirst()) shouldBe Seq(true, false)
      }
    }

    "are no more than the test classes, and have a folder each" in {
      withWorkers(queue(jobs = 3), invoice, ledger) { (moduleDirectory, workers) =>
        workers.map((worker, _) => worker.directory) shouldBe Seq(moduleDirectory / "worker-0", moduleDirectory / "worker-1")
      }
    }

    "have the fork group's own folder where the module has one test class" in {
      withWorkers(queue(jobs = 2), ledger) { (moduleDirectory, workers) =>
        workers.foreach((_, source) => source.takeFirst())

        workers.map((worker, _) => worker.directory) shouldBe Seq(moduleDirectory)
        os.list(moduleDirectory / "claim").map(_.last) shouldBe Seq(ledger.value)
      }
    }
  }

  "The worker of a batch takes every test class as it starts" in {
    withWorkers(batch, invoice, ledger) { (moduleDirectory, workers) =>
      val (_, source) = workers.head
      source.taken shouldBe empty
      source.takeFirst() shouldBe true

      source.taken shouldBe Set(invoice, ledger)
      Seq.fill(3)(source.takeNext()) shouldBe Seq(Some(invoice), Some(ledger), None)
      os.exists(moduleDirectory / "test-classes") shouldBe false
    }
  }

  "A worker that is refused its start exits as not started, without taking a test class, where it" - {
    "takes them from a queue" in {
      aRefusedWorkerShouldTakeNoTestClass(queue(jobs = 1))
    }

    "is given them all at once" in {
      aRefusedWorkerShouldTakeNoTestClass(batch)
    }
  }
}
