package org.scalatest.mill

import java.io.PrintStream
import org.scalatest.events.TestClassName
import scala.concurrent.Future

/** Discovers a module's test classes and starts its test workers, as Mill's test queue or Mill's batches do. */
private[mill] trait WorkerLauncher {

  def discover(stdout: PrintStream, stderr: PrintStream): Set[TestClassName]

  def queue(layout: WorkerLayout): ForkGroupLauncher

  def batches(layout: WorkerLayout): ForkGroupLauncher

  /** Blocks until the worker has ended. */
  def awaitEnd(workerEnd: Future[WorkerProcess]): Unit
}

private[mill] trait ForkGroupLauncher {

  def layout: WorkerLayout

  type LaidOut

  def layOut(forkGroup: PlannedForkGroup): LaidOut

  /**
   * Starts the worker. Calls `workerStarting` on the thread that starts its process, before the process starts, and
   * sends the process's output to `capture`.
   */
  def launch(
      forkGroup: PlannedForkGroup,
      laidOut: LaidOut,
      worker: PlannedWorker,
      runnerArguments: Seq[String],
      capture: OutputCapture,
      workerStarting: () => Unit
  ): Future[WorkerProcess]
}

private[mill] object ForkGroupLauncher {

  // As Mill 1.3.1 does, the test queue forks a worker only where it has a `processFolder` of its own.
  def runsQueueWorkerOnThisThread(forkGroup: PlannedForkGroup, worker: PlannedWorker): Boolean = worker.processFolder == forkGroup.folder

  // An empty class list would select every class, so, as Mill 1.3.1 does, an empty fork group gets an empty queue
  // instead.
  def givesBatchAnEmptyQueue(forkGroup: PlannedForkGroup): Boolean = forkGroup.testClasses.isEmpty

  // As Mill 1.3.1 does, each fork group's batch worker is forked where there is more than one fork group, whatever the
  // module's `testParallelism`.
  def forksBatchWorkers(forkGroupCount: Int): Boolean = forkGroupCount > 1
}
