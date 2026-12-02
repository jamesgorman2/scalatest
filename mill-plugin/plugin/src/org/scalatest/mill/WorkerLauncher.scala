package org.scalatest.mill

import java.io.PrintStream
import org.scalatest.events.TestClassName
import scala.concurrent.Future

/** Discovers a module's test classes and starts its test workers, as Mill's test queue or Mill's batches do. */
private[mill] trait WorkerLauncher {

  def discover(stdout: PrintStream, stderr: PrintStream): Set[TestClassName]

  def forQueue(layout: WorkerLayout): ForkGroupLauncher

  def forBatches(layout: WorkerLayout): ForkGroupLauncher

  def awaitEnd(workerEnd: Future[WorkerProcess]): Unit
}

private[mill] trait ForkGroupLauncher {

  def layout: WorkerLayout

  type LaidOut

  def layOut(forkGroup: PlannedForkGroup): LaidOut

  /** Calls `workerStarting` on the thread that starts the worker's process, before the process starts, and sends the process's output to `capture`. */
  def launch(
      forkGroup: PlannedForkGroup,
      laidOut: LaidOut,
      worker: PlannedWorker,
      runnerArguments: Seq[String],
      capture: OutputCapture,
      workerStarting: () => Unit
  ): Future[WorkerProcess]
}
