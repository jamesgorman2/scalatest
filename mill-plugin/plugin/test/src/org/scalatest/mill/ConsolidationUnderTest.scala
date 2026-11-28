package org.scalatest.mill

import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.FormattingCharacter
import org.scalatest.consolidation.HumanReadableOutputSink
import scala.collection.mutable

private[mill] final class ConsolidationUnderTest {

  private val lines: mutable.ArrayBuffer[String] = mutable.ArrayBuffer.empty[String]

  val consolidation: Consolidation =
    Consolidation.start(Vector(HumanReadableOutputSink(_.writeTo(line => lines += line), Set(FormattingCharacter.WithoutColour))))

  def output: Seq[String] = lines.toSeq

  def outputWithoutSummaryLine: Seq[String] = output.dropRight(1)
}
