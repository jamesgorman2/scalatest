package org.scalatest.mill

import org.scalatest.consolidation.HumanReadableWriter
import org.scalatest.consolidation.JsonWriter
import org.scalatest.consolidation.OutputFilter
import org.scalatest.consolidation.OutputFormatting

private[mill] final case class OutputCharacters(
    outputLetters: Set[OutputLetter],
    outputFormattings: Set[OutputFormatting] = Set.empty,
    outputFilters: Set[OutputFilter] = Set.empty
) {

  def writesHumanReadableOutput: Boolean = outputLetters.contains(OutputLetter.HumanReadable)

  def writesJsonOutput: Boolean = outputLetters.contains(OutputLetter.Json)

  def humanReadableWriter(write: String => Unit): HumanReadableWriter =
    HumanReadableWriter(write, outputFormattings, outputFilters)

  def jsonWriter(write: String => Unit): JsonWriter = JsonWriter(write, outputFilters)
}

private[mill] object OutputCharacters {

  private val known: Set[Char] =
    (OutputLetter.values.map(_.character) ++ OutputFormatting.values.map(_.character) ++ OutputFilter.values.map(_.character)).toSet

  def from(characters: String): Option[OutputCharacters] =
    Option.when(characters.forall(known.contains)) {
      OutputCharacters(
        OutputLetter.values.filter(letter => characters.contains(letter.character)).toSet,
        OutputFormatting.values.filter(formatting => characters.contains(formatting.character)).toSet,
        OutputFilter.values.filter(filter => characters.contains(filter.character)).toSet
      )
    }
}
