package org.scalatest.mill

import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.WorkerIndex
import org.scalatest.events.TestClassName
import org.scalatest.mill.workers.ForkGroupWork
import org.scalatest.mill.workers.PaddedIndex
import org.scalatest.mill.workers.WorkPlan
import org.scalatest.mill.workers.WorkerClaims
import org.scalatest.mill.workers.WorkerLauncher
import org.scalatest.mill.workers.WorkerProvider
import scala.util.Try

/** Where an in-memory test worker gets its test classes. */
private[mill] trait TestClassSource {

  /** Take what a worker takes before its process starts. Give whether the process starts. */
  def takeFirst(): Boolean

  def takeNext(): Option[TestClassName]

  def taken: Set[TestClassName]
}

/** Provides in-memory test workers that get their test classes in either of the ways in which Mill's workers do. */
private[mill] object InMemoryWorkerProvider {

  /** Make the worker whose files are in the given folder. */
  type NewWorker = (Worker, os.Path, TestClassSource) => InMemoryTestWorker

  /**
   * Provide workers that take one test class at a time from their fork group's queue. The queue and the claims are files
   * laid out as Mill 1.3.1 lays them out under test parallelism.
   *
   * @param plan the work of the module
   * @param jobs the most workers that a fork group has
   */
  final class Queue(plan: WorkPlan, moduleDirectory: os.Path, jobs: Int, newWorker: NewWorker) extends WorkerProvider {

    // Mill gives a worker a folder of its own unless the module queues exactly one test class.
    private val haveOwnFolders: Boolean = plan.testClassCount != 1

    def workersFor(work: ForkGroupWork): Seq[WorkerLauncher] = {
      val groupDirectory = moduleDirectory / work.outputDirectory
      val queue = groupDirectory / "test-classes"
      work.testClasses.foreach(testClass => os.write(queue / testClass.value, "", createFolders = true))
      val count = Math.min(jobs, work.testClasses.size)
      (0 until count).map { index =>
        val directory = if (haveOwnFolders) groupDirectory / s"worker-${ PaddedIndex.of(index, count) }" else groupDirectory
        val worker = Worker(work.forkGroup, WorkerIndex(index))
        newWorker(worker, directory, new QueuedTestClasses(queue, directory, worker.index))
      }
    }
  }

  /** Provide one worker for each fork group, which is given all the group's test classes at once. */
  final class Batch(moduleDirectory: os.Path, newWorker: NewWorker) extends WorkerProvider {

    def workersFor(work: ForkGroupWork): Seq[WorkerLauncher] =
      Seq(newWorker(Worker(work.forkGroup, WorkerIndex(0)), moduleDirectory / work.outputDirectory, new BatchedTestClasses(work.testClasses)))
  }

  private final class QueuedTestClasses(queue: os.Path, workerDirectory: os.Path, workerIndex: WorkerIndex) extends TestClassSource {

    private var first: Option[TestClassName] = None

    // Mill's worker lists its queue once, after its first class.
    private lazy val others: Iterator[TestClassName] = claimEach()

    // Mill starts a fork group's first worker even where its queue is empty.
    def takeFirst(): Boolean = {
      os.makeDir.all(workerDirectory / "claim")
      first = claimEach().nextOption()
      first.nonEmpty || workerIndex == WorkerIndex(0)
    }

    def takeNext(): Option[TestClassName] = {
      val next = first.orElse(others.nextOption())
      first = None
      next
    }

    def taken: Set[TestClassName] = new WorkerClaims(workerDirectory).testClassesTaken

    private def claimEach(): Iterator[TestClassName] = os.list(queue).iterator.filter(claim).map(file => TestClassName(file.last))

    private def claim(classFile: os.Path): Boolean = {
      val isClaimed = os.exists(classFile) && Try(os.move(classFile, workerDirectory / "claim" / classFile.last, atomicMove = true)).isSuccess
      if (isClaimed) os.write.append(workerDirectory / "claim.log", s"CLAIM ${ classFile.last } ${ System.nanoTime() }\n")
      isClaimed
    }
  }

  private final class BatchedTestClasses(testClasses: Seq[TestClassName]) extends TestClassSource {

    private val waiting: Iterator[TestClassName] = testClasses.iterator

    private var isGiven: Boolean = false

    def takeFirst(): Boolean = {
      isGiven = true
      true
    }

    def takeNext(): Option[TestClassName] = waiting.nextOption()

    def taken: Set[TestClassName] = if (isGiven) testClasses.toSet else Set.empty
  }
}
