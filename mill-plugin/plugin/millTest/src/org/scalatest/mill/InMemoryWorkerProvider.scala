package org.scalatest.mill

import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.WorkerIndex
import org.scalatest.events.TestClassName
import org.scalatest.mill.workers.ForkGroupLabel
import org.scalatest.mill.workers.ForkGroupWork
import org.scalatest.mill.workers.PaddedIndex
import org.scalatest.mill.workers.WorkPlan
import org.scalatest.mill.workers.WorkerClaims
import org.scalatest.mill.workers.WorkerLauncher
import org.scalatest.mill.workers.WorkerProvider
import scala.util.Try

private[mill] trait TestClassSource {

  /** Returns true if the worker can start. */
  def assignBeforeStart(): Boolean

  def takeNext(): Option[TestClassName]

  def assigned: Set[TestClassName]
}

private[mill] object InMemoryWorkerProvider {

  type CreateWorker = (Worker, os.Path, TestClassSource) => InMemoryTestWorker

  def planOf(forkGroups: Seq[Seq[TestClassName]]): WorkPlan =
    WorkPlan(forkGroups.zipWithIndex.map { (testClasses, position) =>
      val folder = if (forkGroups.size == 1) os.sub else os.sub / s"group-$position"
      ForkGroupWork(ForkGroup.at(position), ForkGroupLabel.of(position, forkGroups.size), folder, testClasses)
    })

  /** The files of the queue and of the claims have the same layout as in Mill 1.3.1 with test parallelism. */
  final class Queue(plan: WorkPlan, moduleDirectory: os.Path, jobs: Int, createWorker: CreateWorker) extends WorkerProvider {

    // Mill gives each worker its own folder, unless the module has exactly one test class.
    private val hasWorkerFolders: Boolean = plan.testClassCount != 1

    def workersFor(work: ForkGroupWork): Seq[WorkerLauncher] = {
      val groupDirectory = moduleDirectory / work.outputDirectory
      val queue = groupDirectory / "test-classes"
      work.testClasses.foreach(testClass => os.write(queue / testClass.value, "", createFolders = true))
      val count = Math.min(jobs, work.testClasses.size)
      (0 until count).map { index =>
        val directory = if (hasWorkerFolders) groupDirectory / s"worker-${ PaddedIndex.of(index, count) }" else groupDirectory
        val worker = Worker(work.forkGroup, WorkerIndex(index))
        createWorker(worker, directory, new QueuedTestClasses(queue, directory, worker.index))
      }
    }
  }

  final class Batch(moduleDirectory: os.Path, createWorker: CreateWorker) extends WorkerProvider {

    def workersFor(work: ForkGroupWork): Seq[WorkerLauncher] =
      Seq(createWorker(Worker(work.forkGroup, WorkerIndex(0)), moduleDirectory / work.outputDirectory, new BatchedTestClasses(work.testClasses)))
  }

  private final class QueuedTestClasses(queue: os.Path, workerDirectory: os.Path, workerIndex: WorkerIndex) extends TestClassSource {

    private val claimLog: os.Path = workerDirectory / "claim.log"

    private var first: Option[TestClassName] = None

    // Mill's worker lists its queue only once, after its first class.
    private lazy val remaining: Iterator[TestClassName] = claimEach()

    // Mill starts the first worker of a fork group even if the queue is empty. Mill claims a worker's first class before the
    // worker's process starts, but the process does not log that claim until it reaches the class.
    def assignBeforeStart(): Boolean = {
      os.makeDir.all(workerDirectory / "claim")
      first = claimEach().nextOption()
      val canStart = first.nonEmpty || workerIndex == WorkerIndex(0)
      if (canStart) os.write.over(claimLog, "")
      canStart
    }

    def takeNext(): Option[TestClassName] = {
      val next = first.orElse(remaining.nextOption())
      first = None
      next.foreach(testClass => os.write.append(claimLog, s"CLAIM ${ testClass.value } ${ System.nanoTime() }\n"))
      next
    }

    def assigned: Set[TestClassName] = new WorkerClaims(workerDirectory).testClassesTaken

    private def claimEach(): Iterator[TestClassName] = os.list(queue).iterator.filter(claim).map(file => TestClassName(file.last))

    private def claim(classFile: os.Path): Boolean =
      os.exists(classFile) && Try(os.move(classFile, workerDirectory / "claim" / classFile.last, atomicMove = true)).isSuccess
  }

  private final class BatchedTestClasses(testClasses: Seq[TestClassName]) extends TestClassSource {

    private val waiting: Iterator[TestClassName] = testClasses.iterator

    private var isAssigned: Boolean = false

    def assignBeforeStart(): Boolean = {
      isAssigned = true
      true
    }

    def takeNext(): Option[TestClassName] = waiting.nextOption()

    def assigned: Set[TestClassName] = if (isAssigned) testClasses.toSet else Set.empty
  }
}
