package org.scalatest.consolidation.testresults.state

private[state] opaque type ExecutionIndex = Int

private[state] object ExecutionIndex {

  def apply(value: Int): ExecutionIndex = value

  given ordering: Ordering[ExecutionIndex] = Ordering.Int
}
