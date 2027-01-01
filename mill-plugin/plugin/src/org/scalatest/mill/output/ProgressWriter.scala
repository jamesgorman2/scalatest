package org.scalatest.mill.output

import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState

/** Writes progress to one output. [[ProgressOutput]] calls it on one thread at a time. */
private[mill] trait ProgressWriter {

  /** If false, `write` must not be called yet. */
  def canWrite: Boolean

  def write(consolidation: ConsolidatedTestResultState): Unit

  /** Writes what the output needs once every module has ended. The human-readable output, if the output has it, follows. */
  def end(finalState: ConsolidatedTestResultState): Unit

  /** Ends the output of an evaluation in which no tests ran at all. No human-readable output follows. */
  def endWithoutResult(finalState: ConsolidatedTestResultState): Unit
}
