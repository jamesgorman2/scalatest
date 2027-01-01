package org.scalatest.mill.output

import org.scalatest.consolidation.Segment
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState

/** Writes progress to one output. [[ProgressOutput]] calls it on one thread at a time. */
private[mill] trait ProgressWriter {

  /** If false, `write` must not be called yet. */
  def canWrite: Boolean

  def write(consolidation: ConsolidatedTestResultState): Unit

  /** Ends the progress output of an evaluation that has a result. Human-readable output can follow. */
  def end(finalState: ConsolidatedTestResultState): Unit

  /** Ends the output of an evaluation in which no tests ran at all. No human-readable output follows. */
  def endWithoutResult(finalState: ConsolidatedTestResultState): Unit
}

extension (text: Vector[Segment]) {
  private[output] def rendered(coloured: Boolean): String = text.map(_.rendered(coloured)).mkString
}
