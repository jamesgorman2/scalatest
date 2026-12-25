package org.scalatest.mill.output

import org.scalatest.consolidation.ConsolidatedWriter
import org.scalatest.consolidation.testresults.state.ConsolidationState

private[mill] type ProgressWriter = ConsolidatedWriter

private[mill] case class ProgressWriters(
  private val writers: Seq[ConsolidatedWriter],
) {

  def write(consolidationState: ConsolidationState): Unit =
    synchronized {
      writers.foreach(_(consolidationState))
    }
}
