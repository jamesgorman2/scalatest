package org.scalatest.mill

import org.scalatest.consolidation.FilteringCharacter
import org.scalatest.consolidation.FormattingCharacter
import org.scalatest.consolidation.HumanReadableWriter
import org.scalatest.consolidation.JsonWriter

private[mill] final case class OutputCharacters(
    outputLetters: Set[OutputLetter],
    formattingCharacters: Set[FormattingCharacter] = Set.empty,
    filteringCharacters: Set[FilteringCharacter] = Set.empty
) {

  def writesHumanReadableOutput: Boolean = outputLetters.contains(OutputLetter.HumanReadable)

  def writesJsonOutput: Boolean = outputLetters.contains(OutputLetter.Json)

  def humanReadableWriter(write: String => Unit): HumanReadableWriter =
    HumanReadableWriter(write, formattingCharacters, filteringCharacters)

  def jsonWriter(write: String => Unit): JsonWriter = JsonWriter(write, filteringCharacters)
}

private[mill] object OutputCharacters {

  private val known: Set[Char] =
    (OutputLetter.values.map(_.character) ++ FormattingCharacter.values.map(_.character) ++ FilteringCharacter.values.map(_.character)).toSet

  def from(characters: String): Option[OutputCharacters] =
    Option.when(characters.forall(known.contains)) {
      OutputCharacters(
        OutputLetter.values.filter(letter => characters.contains(letter.character)).toSet,
        FormattingCharacter.values.filter(formatting => characters.contains(formatting.character)).toSet,
        FilteringCharacter.values.filter(filtering => characters.contains(filtering.character)).toSet
      )
    }
}
