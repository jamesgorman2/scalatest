package org.scalatest.mill

import org.scalatest.consolidation.FilteringCharacter
import org.scalatest.consolidation.FormattingCharacter
import org.scalatest.consolidation.HumanReadableOutput
import org.scalatest.consolidation.HumanReadableOutputSink

private[mill] final case class OutputCharacters(
    outputLetters: Set[OutputLetter],
    formattingCharacters: Set[FormattingCharacter] = Set.empty,
    filteringCharacters: Set[FilteringCharacter] = Set.empty
) {

  def writesHumanReadableOutput: Boolean = outputLetters.contains(OutputLetter.HumanReadable)

  def writesJsonOutput: Boolean = outputLetters.contains(OutputLetter.Json)

  def humanReadableSink(write: HumanReadableOutput => Unit): HumanReadableOutputSink =
    HumanReadableOutputSink(write, formattingCharacters, filteringCharacters)

  private def adding(character: Char): Option[OutputCharacters] =
    OutputLetter.values
      .find(_.character == character)
      .map(letter => copy(outputLetters = outputLetters + letter))
      .orElse(OutputCharacters.formattingCharacterOf(character).map(formatting => copy(formattingCharacters = formattingCharacters + formatting)))
      .orElse(OutputCharacters.filteringCharacterOf(character).map(filtering => copy(filteringCharacters = filteringCharacters + filtering)))
}

private[mill] object OutputCharacters {

  def from(characters: String): Option[OutputCharacters] =
    characters.foldLeft(Option(OutputCharacters(Set.empty)))((parsed, character) => parsed.flatMap(_.adding(character)))

  def characterOf(formatting: FormattingCharacter): Char =
    formatting match {
      case FormattingCharacter.WithoutColour => 'w'
      case FormattingCharacter.Durations => 'd'
    }

  def characterOf(filtering: FilteringCharacter): Char =
    filtering match {
      case FilteringCharacter.SucceededTests => 'c'
      case FilteringCharacter.IgnoredTests => 'x'
      case FilteringCharacter.PendingTests => 'e'
      case FilteringCharacter.InfoMessages => 'o'
      case FilteringCharacter.MarkupMessages => 'm'
      case FilteringCharacter.PendingScopes => 'r'
    }

  private def formattingCharacterOf(character: Char): Option[FormattingCharacter] = FormattingCharacter.values.find(characterOf(_) == character)

  private def filteringCharacterOf(character: Char): Option[FilteringCharacter] = FilteringCharacter.values.find(characterOf(_) == character)
}
