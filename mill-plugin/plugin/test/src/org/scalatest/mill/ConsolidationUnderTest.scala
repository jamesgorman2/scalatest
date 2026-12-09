package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ConsolidationState
import org.scalatest.consolidation.EndedConsolidation
import org.scalatest.consolidation.HumanReadableWriter
import org.scalatest.consolidation.JsonWriter
import org.scalatest.consolidation.ModuleSelector
import org.scalatest.consolidation.OutputFormatting
import scala.collection.mutable

private[mill] final class ConsolidationUnderTest(
    now: () => Instant = () => Instant.EPOCH,
    moduleSelectors: Vector[ModuleSelector] = Vector.empty,
    buildTool: BuildTool = BuildTool("Mill", "1.3.1")
) {

  val consolidation: Consolidation = Consolidation.start(moduleSelectors, buildTool, now)

  @volatile private var ended: Option[EndedConsolidation] = None

  def end(): ConsolidationState = {
    val endedConsolidation = consolidation.end()
    ended = Some(endedConsolidation)
    endedConsolidation.state
  }

  /** The human-readable output without colour, written from the consolidation once it has ended. */
  def output: Seq[String] = humanReadableOutput(Set(OutputFormatting.WithoutColour))

  /** The human-readable output in colour, written from the consolidation once it has ended. */
  def colouredOutput: Seq[String] = humanReadableOutput(Set.empty)

  def outputWithoutSummaryLine: Seq[String] = output.dropRight(1)

  /** The JSON text, written from the consolidation once it has ended. */
  def jsonText: String = {
    val text = new StringBuilder
    endedConsolidation.write(Vector(JsonWriter(piece => text.append(piece))))
    text.toString
  }

  def jsonOutput: JsonOutputRoot = JsonOutputRoot.read(jsonText)

  private def humanReadableOutput(outputFormattings: Set[OutputFormatting]): Seq[String] = {
    val lines = mutable.ArrayBuffer.empty[String]
    endedConsolidation.write(Vector(HumanReadableWriter(line => lines += line, outputFormattings)))
    lines.toSeq
  }

  private def endedConsolidation: EndedConsolidation = ended.getOrElse(throw new IllegalStateException("the consolidation has not ended"))
}
