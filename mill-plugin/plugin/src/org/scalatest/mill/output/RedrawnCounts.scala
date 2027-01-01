package org.scalatest.mill.output

import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.{CountsLine, Writer}

/**
 * Writes progress to the progress line. `end` and `endWithoutResult` remove the line.
 *
 * @param stdout                     gets the final counts, because the progress line does not stay on the console
 * @param humanReadableOutputFollows if true, `end` does not write the final counts, because the human-readable output
 *                                   gives them
 */
private[mill] final class RedrawnCounts(
  progressLine:               ProgressLine,
  stdout:                     Writer,
  coloured:                   Boolean,
  humanReadableOutputFollows: Boolean,
) extends ProgressWriter {

  def canWrite: Boolean = true

  def write(consolidation: ConsolidatedTestResultState): Unit = progressLine.show(textOf(consolidation))

  def end(finalState: ConsolidatedTestResultState): Unit =
    if (humanReadableOutputFollows) progressLine.remove() else endWithoutResult(finalState)

  def endWithoutResult(finalState: ConsolidatedTestResultState): Unit = {
    progressLine.remove()
    stdout.println(textOf(finalState))
  }

  private def textOf(consolidation: ConsolidatedTestResultState): String = CountsLine.orDiscoveryMessage(consolidation).rendered(coloured)
}
