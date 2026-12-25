package org.scalatest.consolidation.testresults.state

private[state] opaque type StartOrder = Int

private[state] object StartOrder {

  val first: StartOrder = 1

  given ordering: Ordering[StartOrder] = Ordering.Int

  extension (order: StartOrder) {
    def next: StartOrder = order + 1
  }
}
