package org.scalatest.consolidation

private[consolidation] class HumanReadableWriter (
  write: String => Unit,
  formattingCharacters: Set[FormattingCharacter] = Set.empty,
  filteringCharacters: Set[FilteringCharacter] = Set.empty
) extends ConsolidatedWriter {
  def apply(consolidatedRoot: ConsolidatedRoot): Unit = {
    val showsDurations = formattingCharacters.contains(FormattingCharacter.Durations)
    val coloured = !formattingCharacters.contains(FormattingCharacter.WithoutColour)
    new HumanReadableOutput(consolidatedRoot, showsDurations, filteringCharacters)
      .lines
      .map(_.rendered(coloured))
      .foreach(write)
  }
}
