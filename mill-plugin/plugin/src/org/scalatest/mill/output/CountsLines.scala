package org.scalatest.mill.output

import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.{CountsLine, Segment, Writer}

import scala.concurrent.duration.FiniteDuration

/**
 * Writes progress as whole lines: the discovery message, then a counts line each time that the counts have changed.
 *
 * @param interval                   the shortest time between two counts lines while the tests run
 * @param now                        the time since a fixed moment
 * @param humanReadableOutputFollows if true, the end with a result does not add a line, because the human-readable
 *                                   output gives the final counts
 */
private[mill] final class CountsLines(
  writer:                     Writer,
  interval:                   FiniteDuration,
  now:                        () => FiniteDuration,
  coloured:                   Boolean,
  humanReadableOutputFollows: Boolean,
) extends ProgressWriter {

  private var lastLine: Option[WrittenLine] = None

  def canWrite: Boolean =
    lastLine.forall(line => line.text == CountsLine.discoveryMessage || now() - line.writtenAt >= interval)

  def write(consolidation: ConsolidatedTestResultState): Unit = {
    val text = CountsLine.orDiscoveryMessage(consolidation)
    if (!lastLine.exists(_.text == text)) {
      writer.println(text.map(_.rendered(coloured)).mkString)
      lastLine = Some(WrittenLine(text, writtenAt = now()))
    }
  }

  def end(finalState: ConsolidatedTestResultState): Unit = if (!humanReadableOutputFollows) write(finalState)

  def endWithoutResult(finalState: ConsolidatedTestResultState): Unit = write(finalState)
}

private final case class WrittenLine(text: Vector[Segment], writtenAt: FiniteDuration)
