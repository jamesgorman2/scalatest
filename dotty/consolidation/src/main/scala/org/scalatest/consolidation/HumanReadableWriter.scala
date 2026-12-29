package org.scalatest.consolidation

import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState

final class HumanReadableWriter(
  writer:             Writer,
  outputFormattings: Set[OutputFormatting] = Set.empty,
  outputFilters:     Set[OutputFilter] = Set.empty
) extends ConsolidatedWriter {
  def apply(consolidation: ConsolidatedTestResultState): Unit = {
    val showsDurations = outputFormattings.contains(OutputFormatting.Durations)
    val coloured = !outputFormattings.contains(OutputFormatting.WithoutColour)
    new HumanReadableOutput(consolidation, showsDurations, outputFilters)
      .lines
      .map(_.rendered(coloured))
      .foreach(writer.println)
  }
}
