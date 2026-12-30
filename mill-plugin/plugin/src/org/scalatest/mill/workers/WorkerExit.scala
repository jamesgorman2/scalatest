package org.scalatest.mill.workers

import org.scalatest.consolidation.WorkerResultEntry

private[mill] enum WorkerExit {
  case WithResult(entries: Vector[WorkerResultEntry])
  // The process exited without writing its `out.json`, eg when its JVM died.
  case WithoutResult
  // No process started, because the worker was not allowed to start or its queue was empty.
  case NotStarted

  def startedProcess: Boolean = this != NotStarted

  /** The entries of the worker's result, or `None` if the worker did not write one. */
  def result: Option[Vector[WorkerResultEntry]] =
    this match {
      case WithResult(entries) => Some(entries)
      case WithoutResult | NotStarted => None
    }
}
