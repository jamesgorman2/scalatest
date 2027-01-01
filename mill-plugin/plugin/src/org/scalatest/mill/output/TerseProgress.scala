package org.scalatest.mill.output

import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.{TerseResults, Writer}

/**
 * Writes progress as one character for each result, all on one line.
 *
 * @param humanReadableOutputFollows if true, `end` ends the line of characters, so that the human-readable output starts on
 *                                   a line of its own
 */
private[mill] final class TerseProgress(writer: Writer, coloured: Boolean, humanReadableOutputFollows: Boolean) extends ProgressWriter {

  private val results: TerseResults = new TerseResults

  private var hasWritten: Boolean = false

  def canWrite: Boolean = true

  def write(consolidation: ConsolidatedTestResultState): Unit = {
    val characters = results.newIn(consolidation)
    if (characters.nonEmpty) {
      writer.print(flush = true)(characters.rendered(coloured))
      hasWritten = true
    }
  }

  def end(finalState: ConsolidatedTestResultState): Unit = {
    write(finalState)
    if (humanReadableOutputFollows && hasWritten) writer.println("")
  }

  /**
   * Writes nothing. If a selected module cannot be run, every selected module has aborted in the final state. `write` would
   * then add an `M`, the character of an aborted module, for each of them.
   */
  def endWithoutResult(finalState: ConsolidatedTestResultState): Unit = ()
}
