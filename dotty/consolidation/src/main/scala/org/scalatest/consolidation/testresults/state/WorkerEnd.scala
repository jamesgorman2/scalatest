package org.scalatest.consolidation.testresults.state

private[state] enum WorkerEnd(val description: String) {
  case WithResult    extends WorkerEnd("having written its result")
  case WithoutResult extends WorkerEnd("without writing its result")
}

private[state] object WorkerEnd {

  def from(wroteResult: Boolean): WorkerEnd = if (wroteResult) WithResult else WithoutResult
}
