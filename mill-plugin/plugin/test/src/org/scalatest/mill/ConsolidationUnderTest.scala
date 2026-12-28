package org.scalatest.mill

import org.scalatest.consolidation.HumanReadableWriter
import org.scalatest.consolidation.JsonWriter
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.OutputFormatting
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.consolidation.testresults.state.ModuleResultStateBuilder

private[mill] final class ConsolidationUnderTest {

  val consolidation: ConsolidatedTestResultStateBuilder = SelectedModulesConsolidation.start(Nil)

  def module(name: ModuleName): ModuleResultStateBuilder = consolidation.module(name)

  /** Ends each module still open, as the module's own run does, then ends the consolidation. */
  def end(): ConsolidatedTestResultState = {
    consolidation.state.modules.filterNot(_.complete).foreach(module => consolidation.module(module.name).end())
    consolidation.end()
    consolidation.state
  }

  /** The human-readable output without colour, written from the consolidation once it has ended. */
  def output: Seq[String] = humanReadableOutput(Set(OutputFormatting.WithoutColour))

  /** The human-readable output in colour, written from the consolidation once it has ended. */
  def colouredOutput: Seq[String] = humanReadableOutput(Set.empty)

  def outputWithoutSummaryLine: Seq[String] = output.dropRight(1)

  /** The JSON text, written from the consolidation once it has ended. */
  def jsonText: String = {
    val writer = new RecordingWriter
    JsonWriter(writer)(endedState)
    writer.text
  }

  private def humanReadableOutput(outputFormattings: Set[OutputFormatting]): Seq[String] = {
    val writer = new RecordingWriter
    HumanReadableWriter(writer, outputFormattings)(endedState)
    writer.lines
  }

  private def endedState: ConsolidatedTestResultState = {
    val state = consolidation.state
    if (!state.complete) {
      throw new IllegalStateException("the consolidation has not ended")
    }
    state
  }
}
