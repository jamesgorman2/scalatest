package org.scalatest.mill.workers

private[mill] enum WorkerExit {
  case WithResult
  // The process exited without writing its `out.json`, eg when its JVM died.
  case WithoutResult
  // Mill's test queue does not start a process for a worker that finds its queue empty.
  case NotStarted

  def startedProcess: Boolean = this != NotStarted
}
