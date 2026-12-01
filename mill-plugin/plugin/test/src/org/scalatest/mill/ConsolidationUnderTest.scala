package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.FormattingCharacter
import org.scalatest.consolidation.HumanReadableWriter
import org.scalatest.consolidation.JsonWriter
import scala.collection.mutable

private[mill] final class ConsolidationUnderTest(now: () => Instant = () => Instant.EPOCH) {

  val consolidation: Consolidation = Consolidation.start(Vector.empty, BuildTool("Mill", "1.3.1"), now)

  /** The human-readable output, written from the consolidation once it has ended. */
  def output: Seq[String] = outputFormattedWith(Set(FormattingCharacter.WithoutColour))

  def outputWithoutSummaryLine: Seq[String] = output.dropRight(1)

  /** The JSON output, written from the consolidation once it has ended. */
  def jsonOutput: JsonOutputRoot = {
    val text = new StringBuilder
    consolidation.write(Vector(JsonWriter(piece => text.append(piece))))
    JsonOutputRoot.read(text.toString)
  }

  private def outputFormattedWith(formattingCharacters: Set[FormattingCharacter]): Seq[String] = {
    val lines = mutable.ArrayBuffer.empty[String]
    consolidation.write(Vector(HumanReadableWriter(line => lines += line, formattingCharacters)))
    lines.toSeq
  }
}
