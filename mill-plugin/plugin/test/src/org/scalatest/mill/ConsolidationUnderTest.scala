package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ConsolidationState
import org.scalatest.consolidation.EndedConsolidation
import org.scalatest.consolidation.FormattingCharacter
import org.scalatest.consolidation.HumanReadableWriter
import org.scalatest.consolidation.JsonWriter
import scala.collection.mutable

private[mill] final class ConsolidationUnderTest(now: () => Instant = () => Instant.EPOCH) {

  val consolidation: Consolidation = Consolidation.start(Vector.empty, BuildTool("Mill", "1.3.1"), now)

  @volatile private var ended: Option[EndedConsolidation] = None

  def end(): ConsolidationState = {
    val endedConsolidation = consolidation.end()
    ended = Some(endedConsolidation)
    endedConsolidation.state
  }

  /** The human-readable output, written from the consolidation once it has ended. */
  def output: Seq[String] = {
    val lines = mutable.ArrayBuffer.empty[String]
    endedConsolidation.write(Vector(HumanReadableWriter(line => lines += line, Set(FormattingCharacter.WithoutColour))))
    lines.toSeq
  }

  def outputWithoutSummaryLine: Seq[String] = output.dropRight(1)

  /** The JSON output, written from the consolidation once it has ended. */
  def jsonOutput: JsonOutputRoot = {
    val text = new StringBuilder
    endedConsolidation.write(Vector(JsonWriter(piece => text.append(piece))))
    JsonOutputRoot.read(text.toString)
  }

  private def endedConsolidation: EndedConsolidation = ended.getOrElse(throw new IllegalStateException("the consolidation has not ended"))
}
