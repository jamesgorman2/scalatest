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

/** Where an in-memory test worker gets its test classes. */
private[mill] trait TestClassSource {

  /** Take the test classes that the worker takes before it starts. Give whether it starts. */
  def takeFirst(): Boolean

  def takeNext(): Option[TestClassName]

  def taken: Set[TestClassName]
}

/** Provides in-memory test workers that get their test classes in either of the ways in which Mill's workers do. */
private[mill] object InMemoryWorkerProvider {

  /** Make the worker whose files are in the given folder. */
  type NewWorker = (Worker, os.Path, TestClassSource) => InMemoryTestWorker

  /**
   * Plan the work of a module whose fork groups have the given test classes. An only fork group works in the module
   * directory, and each of several in the folder `group-<position>`.
   */
  def planOf(forkGroups: Seq[Seq[TestClassName]]): WorkPlan =
    WorkPlan(forkGroups.zipWithIndex.map { (testClasses, position) =>
      val folder = if (forkGroups.size == 1) os.sub else os.sub / s"group-$position"
      ForkGroupWork(ForkGroup.at(position), ForkGroupLabel.of(position, forkGroups.size), folder, testClasses)
    })

  /**
   * Provide workers that take one test class at a time from their fork group's queue. The queue and the claims are files
   * laid out as Mill 1.3.1 lays them out under test parallelism.
   *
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

    private val claimLog: os.Path = workerDirectory / "claim.log"

    private var first: Option[TestClassName] = None

    // Mill's worker lists its queue once, after its first class.
    private lazy val others: Iterator[TestClassName] = claimEach()

    // Mill starts a fork group's first worker even where its queue is empty. Mill claims a worker's first class before the
    // worker's process starts, and the process logs that claim only as it comes to the class.
    def takeFirst(): Boolean = {
      os.makeDir.all(workerDirectory / "claim")
      first = claimEach().nextOption()
      val starts = first.nonEmpty || workerIndex == WorkerIndex(0)
      if (starts) os.write.over(claimLog, "")
      starts
    }

    def takeNext(): Option[TestClassName] = {
      val next = first.orElse(others.nextOption())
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

    private var isGiven: Boolean = false

    def takeFirst(): Boolean = {
      isGiven = true
      true
    }

    def takeNext(): Option[TestClassName] = waiting.nextOption()

    def taken: Set[TestClassName] = if (isGiven) testClasses.toSet else Set.empty
  }
}
