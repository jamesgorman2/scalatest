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
import org.scalatest.mill.workers.TestQueueDrain
import org.scalatest.mill.workers.WorkPlan
import org.scalatest.mill.workers.WorkerExit
import org.scalatest.mill.workers.WorkerProvider
import scala.concurrent.Future
import scala.util.Success

final class InMemoryWorkerProviderSpec extends AnyFreeSpec with should.Matchers {

  private type CreateProvider = (WorkPlan, os.Path, InMemoryWorkerProvider.CreateWorker) => WorkerProvider

  private val invoice: TestClassName = TestClassName("core.InvoiceSpec")

  private val ledger: TestClassName = TestClassName("core.LedgerSpec")

  private val statement: TestClassName = TestClassName("core.StatementSpec")

  private def queue(jobs: Int): CreateProvider = new InMemoryWorkerProvider.Queue(_, _, jobs, _)

  private val batch: CreateProvider = (_, moduleDirectory, createWorker) => new InMemoryWorkerProvider.Batch(moduleDirectory, createWorker)

  private def planOf(forkGroups: Seq[Seq[TestClassName]]): WorkPlan =
    WorkPlan(forkGroups.zipWithIndex.map { (testClasses, position) =>
      val folder = if (forkGroups.size == 1) os.sub else os.sub / s"group-$position"
      ForkGroupWork(ForkGroup.at(position), ForkGroupLabel.of(position, forkGroups.size), folder, testClasses)
    })

  private def withLaunchedWorkers[A](createProvider: CreateProvider, forkGroups: Seq[TestClassName]*)(test: (os.Path, Seq[InMemoryTestWorker]) => A): A =
    TemporaryFolder.within("in-memory-worker-provider") { moduleDirectory =>
      val threads = new InMemoryBuildThreads
      val module = SelectedModulesConsolidation.start(Nil).module(ModuleName("core.test"))
      var workers = Vector.empty[InMemoryTestWorker]
      val plan = planOf(forkGroups)
      val provider = createProvider(
        plan,
        moduleDirectory,
        (id, directory, source) => {
          workers :+= new InMemoryTestWorker(id, directory, source, InMemoryTestClass(_, tests = Nil), haltOnFailure = false, threads, onExit = () => ())
          workers.last
        }
      )
      plan.forkGroups.foreach(provider.workersFor)
      workers.foreach { worker =>
        val reader = worker.eventLog.newReader(() => module.addRun(Some(worker.worker)), hasExited = () => worker.hasExited)
        ScalaTestWorker.start(module, worker.worker, reader, newOutput, () => worker.assignedTestClasses, canStart = () => true)(launch(worker, _))
      }
      try {
        test(moduleDirectory, workers)
      } finally {
        workers.filterNot(_.hasExited).foreach(_.exitNow())
      }
    }

  private def launch(worker: InMemoryTestWorker, requestStart: () => Boolean): Future[WorkerExit] =
    worker.launch(worker.directory / "event-log.jsonl", newOutput, requestStart)

  private def newOutput: RunnerOutputCapture = new RunnerOutputCapture(StandardCharsets.UTF_8)

  private def aWorkerThatIsNotAllowedToStartShouldNotBeAssignedATestClass(createProvider: CreateProvider): Assertion =
    withLaunchedWorkers(createProvider, Seq(ledger)) { (_, workers) =>
      val worker = workers.head
      val exit = launch(worker, requestStart = () => false)

      worker.start() shouldBe false
      (exit.value, worker.assignedTestClasses) shouldBe ((Some(Success(WorkerExit.NotStarted)), Set.empty))
    }

  private def testClassesAssignedAfterAFailedLaunch(createProvider: CreateProvider): Set[TestClassName] =
    withLaunchedWorkers(createProvider, Seq(invoice, ledger)) { (_, workers) =>
      workers.head.failToLaunch(new IllegalStateException("the worker's files cannot be written"))
      workers.head.assignedTestClasses
    }

  "The workers of a queue" - {
    "each take one test class at a time, and leave the others in the queue" in {
      withLaunchedWorkers(queue(jobs = 2), Seq(invoice, ledger, statement)) { (moduleDirectory, workers) =>
        workers.foreach(_.start())
        workers.head.startNextTestClass()

        workers.map(_.assignedTestClasses) shouldBe Seq(Set(invoice), Set(ledger))
        workers.map(_.testClassesStarted) shouldBe Seq(Seq(invoice), Nil)
        os.list(moduleDirectory / "test-classes").map(_.last) shouldBe Seq(statement.value)
      }
    }

    "log the claim of their first test class when they start it, and the claim of each later one when they take it" in {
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

    "do not find any more test classes after the queue is drained" in {
      withLaunchedWorkers(queue(jobs = 1), Seq(invoice, ledger)) { (moduleDirectory, workers) =>
        val worker = workers.head
        worker.start()
        worker.startNextTestClass()
        worker.finishTestClass()
        new TestQueueDrain().drain(moduleDirectory)

        (worker.startNextTestClass(), worker.assignedTestClasses) shouldBe ((false, Set(invoice)))
      }
    }

    "do not start if the queue is empty, except for the first worker of the fork group" in {
      withLaunchedWorkers(queue(jobs = 2), Seq(invoice, ledger)) { (moduleDirectory, workers) =>
        new TestQueueDrain().drain(moduleDirectory)

        workers.map(_.start()) shouldBe Seq(true, false)
      }
    }

    "each have their own folder, and are limited to one worker for each test class" in {
      withLaunchedWorkers(queue(jobs = 3), Seq(invoice, ledger)) { (moduleDirectory, workers) =>
        workers.map(_.directory) shouldBe Seq(moduleDirectory / "worker-0", moduleDirectory / "worker-1")
      }
    }

    "each have their own folder in the folder of their fork group, if there are several fork groups with one test class each" in {
      withLaunchedWorkers(queue(jobs = 2), Seq(invoice), Seq(ledger)) { (moduleDirectory, workers) =>
        workers.map(_.directory) shouldBe Seq(moduleDirectory / "group-0" / "worker-0", moduleDirectory / "group-1" / "worker-0")
      }
    }

    "use the folder of the fork group, if the module has only one test class" in {
      withLaunchedWorkers(queue(jobs = 2), Seq(ledger)) { (moduleDirectory, workers) =>
        workers.foreach(_.start())

        workers.map(_.directory) shouldBe Seq(moduleDirectory)
        os.list(moduleDirectory / "claim").map(_.last) shouldBe Seq(ledger.value)
      }
    }
  }

  "The worker of a batch is assigned every test class, even before it starts, and runs them all" in {
    withLaunchedWorkers(batch, Seq(invoice, ledger)) { (moduleDirectory, workers) =>
      val worker = workers.head

      worker.assignedTestClasses shouldBe Set(invoice, ledger)
      os.exists(moduleDirectory / "test-classes") shouldBe false
      worker.runToEnd()
      worker.testClassesStarted shouldBe Seq(invoice, ledger)
    }
  }

  "A worker whose launch fails is still assigned" - {
    "its first test class, if it takes its test classes from a queue" in {
      testClassesAssignedAfterAFailedLaunch(queue(jobs = 1)) shouldBe Set(invoice)
    }

    "every test class, if it is the worker of a batch" in {
      testClassesAssignedAfterAFailedLaunch(batch) shouldBe Set(invoice, ledger)
    }
  }

  "A worker that is not allowed to start exits as not started, and is not assigned a test class from" - {
    "a queue" in {
      aWorkerThatIsNotAllowedToStartShouldNotBeAssignedATestClass(queue(jobs = 1))
    }

    "a batch" in {
      aWorkerThatIsNotAllowedToStartShouldNotBeAssignedATestClass(batch)
    }
  }
}
