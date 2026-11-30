package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.FormattingCharacter
import org.scalatest.consolidation.HumanReadableWriter
import scala.collection.mutable

private[mill] final class ConsolidationUnderTest(now: () => Instant = () => Instant.EPOCH) {

  val consolidation: Consolidation = Consolidation.start(Vector.empty, BuildTool("Mill", "1.3.1"), now)

  /** The human-readable output, written from the consolidation once it has ended. */
  def output: Seq[String] = outputFormattedWith(Set(FormattingCharacter.WithoutColour))

  def outputWithoutSummaryLine: Seq[String] = output.dropRight(1)

  def outputWithDurations: Seq[String] = outputFormattedWith(Set(FormattingCharacter.WithoutColour, FormattingCharacter.Durations))

  private def outputFormattedWith(formattingCharacters: Set[FormattingCharacter]): Seq[String] = {
    val lines = mutable.ArrayBuffer.empty[String]
    consolidation.write(Vector(HumanReadableWriter(line => lines += line, formattingCharacters)))
    lines.toSeq
  }
}
