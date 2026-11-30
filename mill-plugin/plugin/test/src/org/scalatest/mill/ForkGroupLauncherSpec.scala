package org.scalatest.mill

import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.WorkerIndex
import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ForkGroupLauncherSpec extends AnyWordSpec with should.Matchers {

  private def forkGroupHolding(testClasses: Seq[TestClassName]): PlannedForkGroup =
    PlannedForkGroup(ForkGroup.at(0), ForkGroupLabel.of(0, 2), PathUnderModule("group-0"), testClasses, Nil)

  private def workerIn(processFolder: PathUnderModule): PlannedWorker = PlannedWorker(Worker(ForkGroup.at(0), WorkerIndex(0)), processFolder)

  "Choosing where a queue worker runs" when {
    "the worker's processFolder is its fork group's folder" should {
      "run the worker on this thread" in {
        ForkGroupLauncher.runsQueueWorkerOnThisThread(forkGroupHolding(Nil), workerIn(PathUnderModule("group-0"))) shouldBe true
      }
    }

    "the worker has a processFolder of its own" should {
      "not run the worker on this thread" in {
        ForkGroupLauncher.runsQueueWorkerOnThisThread(forkGroupHolding(Nil), workerIn(PathUnderModule("group-0", "worker-0"))) shouldBe false
      }
    }
  }

  "Choosing what a batch fork group selects" when {
    "the fork group holds no class" should {
      "give it an empty queue" in {
        ForkGroupLauncher.givesBatchAnEmptyQueue(forkGroupHolding(Nil)) shouldBe true
      }
    }

    "the fork group holds a class" should {
      "not give it an empty queue" in {
        ForkGroupLauncher.givesBatchAnEmptyQueue(forkGroupHolding(Seq(TestClassName("samples.A1")))) shouldBe false
      }
    }
  }

  "Choosing whether batch workers fork" when {
    "the module has one fork group" should {
      "not fork" in {
        ForkGroupLauncher.forksBatchWorkers(1) shouldBe false
      }
    }

    "the module has two fork groups" should {
      "fork" in {
        ForkGroupLauncher.forksBatchWorkers(2) shouldBe true
      }
    }
  }
}
