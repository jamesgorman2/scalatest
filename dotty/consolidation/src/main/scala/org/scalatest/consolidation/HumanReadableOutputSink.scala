package org.scalatest.consolidation

/**
 * A sink for one human-readable output, with the formatting and filtering characters of the output argument that names
 * it. Each sink's formatting and filtering characters apply to its output alone.
 *
 * @param write receives the human-readable output once, from [[Consolidation#end]]
 * @param formattingCharacters the output is in colour unless these hold [[FormattingCharacter.WithoutColour]], and
 *                             shows durations only if they hold [[FormattingCharacter.Durations]]
 * @param filteringCharacters the output omits the lines these name, as [[FilteringCharacter]] describes; its summary
 *                            line still counts every suite and test
 */
final case class HumanReadableOutputSink(
  write: HumanReadableOutput => Unit,
  formattingCharacters: Set[FormattingCharacter] = Set.empty,
  filteringCharacters: Set[FilteringCharacter] = Set.empty
) {

  private[consolidation] def outputOf(root: ConsolidatedRoot): HumanReadableOutput = {
    val showsDurations = formattingCharacters.contains(FormattingCharacter.Durations)
    val coloured = !formattingCharacters.contains(FormattingCharacter.WithoutColour)
    new HumanReadableOutput(new HumanReadableOutputLayout(showsDurations, filteringCharacters).lines(root), coloured)
  }
}
