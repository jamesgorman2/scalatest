package org.scalatest.mill

import java.nio.charset.StandardCharsets
import org.scalatest.Assertion
import org.scalatest.consolidation.ForkGroup
import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.mill.output.RunnerOutputCapture
import org.scalatest.mill.workers.ForkGroupLabel
import org.scalatest.mill.workers.ForkGroupWork
import org.scalatest.mill.workers.WorkerExit
import org.scalatest.mill.workers.WorkerProvider
import org.scalatest.wordspec.AnyWordSpec
import scala.util.Success

final class InMemoryWorkerProviderSpec extends AnyWordSpec with should.Matchers {

  private val work: ForkGroupWork = ForkGroupWork(ForkGroup.at(0), ForkGroupLabel.of(0, 1), os.sub, Seq(TestClassName("core.LedgerSpec")))

  private def aRefusedWorkerShouldTakeNoTestClass(providerIn: (os.Path, InMemoryWorkerProvider.NewWorker) => WorkerProvider): Assertion =
    TemporaryFolder.within("in-memory-worker-provider") { moduleDirectory =>
      val threads = new SteppedThreads
      var workers = Vector.empty[InMemoryTestWorker]
      val provider = providerIn(
        moduleDirectory,
        (id, directory, source) => {
          workers :+= new InMemoryTestWorker(id, directory, source, testsOf = _ => Nil, threads, onExit = () => ())
          workers.last
        }
      )
      val launcher = provider.workersFor(work).head
      val exit = launcher.launch(launcher.directory / "event-log.jsonl", new RunnerOutputCapture(StandardCharsets.UTF_8), tryStart = () => false)

      workers.head.start() shouldBe false
      (exit.value, launcher.testClassesTaken) shouldBe ((Some(Success(WorkerExit.NotStarted)), Set.empty))
    }

  "A worker that is refused its start" should {
    "exit as not started, without taking a test class, where it takes them from a queue" in {
      aRefusedWorkerShouldTakeNoTestClass(new InMemoryWorkerProvider.Queue(_, jobs = 1, _))
    }

    "exit as not started, without taking a test class, where it is given them all at once" in {
      aRefusedWorkerShouldTakeNoTestClass(new InMemoryWorkerProvider.Batch(_, _))
    }
  }
}
