package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.WorkerResultEntry

private[state] enum WorkerEnd(val description: String) {
  case WithResult(entries: Vector[WorkerResultEntry]) extends WorkerEnd("having written its result")
  case WithoutResult                                  extends WorkerEnd("without writing its result")

  def wroteResult: Boolean = this != WithoutResult
}

private[state] object WorkerEnd {

  def from(result: Option[Vector[WorkerResultEntry]]): WorkerEnd = result.fold(WithoutResult)(WithResult(_))
}
