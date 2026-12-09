package org.scalatest.consolidation

final class HumanReadableWriter(
  write:             String => Unit,
  outputFormattings: Set[OutputFormatting] = Set.empty,
  outputFilters:     Set[OutputFilter] = Set.empty
) extends ConsolidatedWriter {
  def apply(consolidatedRoot: ConsolidatedRoot): Unit = {
    val showsDurations = outputFormattings.contains(OutputFormatting.Durations)
    val coloured = !outputFormattings.contains(OutputFormatting.WithoutColour)
    new HumanReadableOutput(consolidatedRoot, showsDurations, outputFilters)
      .lines
      .map(_.rendered(coloured))
      .foreach(write)
  }
}
