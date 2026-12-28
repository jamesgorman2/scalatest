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

/** Provides the test classes of one in-memory test worker. */
private[mill] trait TestClassSource {

  /** Takes the test classes that the worker takes before it starts. Returns true if the worker can start. */
  def takeBeforeStart(): Boolean

  def takeNext(): Option[TestClassName]

  def taken: Set[TestClassName]
}

/** Provides in-memory test workers. They get their test classes in the same two ways as Mill's workers. */
private[mill] object InMemoryWorkerProvider {

  /** Creates a worker. The path is the folder of the worker's files. */
  type CreateWorker = (Worker, os.Path, TestClassSource) => InMemoryTestWorker

  /**
   * Plans the work of a module. If the module has one fork group, the group uses the module directory. Otherwise, each fork
   * group uses its own folder, `group-<position>`.
   *
   * @param forkGroups the test classes of each fork group
   */
  def planOf(forkGroups: Seq[Seq[TestClassName]]): WorkPlan =
    WorkPlan(forkGroups.zipWithIndex.map { (testClasses, position) =>
      val folder = if (forkGroups.size == 1) os.sub else os.sub / s"group-$position"
      ForkGroupWork(ForkGroup.at(position), ForkGroupLabel.of(position, forkGroups.size), folder, testClasses)
    })

  /**
   * Provides workers that take one test class at a time from their fork group's queue. The files of the queue and of the
   * claims have the same layout as in Mill 1.3.1 with test parallelism.
   *
   * @param jobs the maximum number of workers for each fork group
   */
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

  /** Provides one worker for each fork group. The worker receives all the test classes of the fork group at once. */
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
    def takeBeforeStart(): Boolean = {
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

    def taken: Set[TestClassName] = new WorkerClaims(workerDirectory).testClassesTaken

    private def claimEach(): Iterator[TestClassName] = os.list(queue).iterator.filter(claim).map(file => TestClassName(file.last))

    private def claim(classFile: os.Path): Boolean =
      os.exists(classFile) && Try(os.move(classFile, workerDirectory / "claim" / classFile.last, atomicMove = true)).isSuccess
  }

  private final class BatchedTestClasses(testClasses: Seq[TestClassName]) extends TestClassSource {

    private val waiting: Iterator[TestClassName] = testClasses.iterator

    private var isTaken: Boolean = false

    def takeBeforeStart(): Boolean = {
      isTaken = true
      true
    }

    def takeNext(): Option[TestClassName] = waiting.nextOption()

    def taken: Set[TestClassName] = if (isTaken) testClasses.toSet else Set.empty
  }
}
