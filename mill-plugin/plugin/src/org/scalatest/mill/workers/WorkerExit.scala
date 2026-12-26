package org.scalatest.mill.workers

private[mill] enum WorkerExit {
  case WithResult
  // The process exited without writing its `out.json`, eg when its JVM died.
  case WithoutResult
  // No process started: the worker was refused its start, or it found its queue empty.
  case NotStarted

  def startedProcess: Boolean = this != NotStarted
}
