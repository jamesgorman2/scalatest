package org.scalatest.mill.workers

private[mill] enum WorkerExit {
  case WithResult
  // The process exited without writing its `out.json`, eg when its JVM died.
  case WithoutResult
  // No process started, because the worker was not allowed to start or its queue was empty.
  case NotStarted

  def startedProcess: Boolean = this != NotStarted
}
