package org.scalatest.mill

import org.scalatest.mill.OutputLetter.HumanReadable
import org.scalatest.mill.OutputLetter.Json
import org.scalatest.mill.OutputLetter.Progress

private[mill] enum OutputArgumentKind(val flag: String, outputLetterSets: Seq[Set[OutputLetter]]) {
  case Stdout extends OutputArgumentKind("-o", Seq(Set.empty, Set(HumanReadable), Set(Progress), Set(HumanReadable, Progress)))
  case File extends OutputArgumentKind("-f", Seq(Set(Json), Set(HumanReadable), Set(Progress), Set(HumanReadable, Progress)))

  def unapply(argument: String): Option[OutputCharacters] =
    Option
      .when(argument.startsWith(flag))(argument.drop(flag.length))
      .flatMap(OutputCharacters.from)
      .filter(characters => outputLetterSets.contains(characters.outputLetters))

  /** The argument of this kind that holds only `letter`, such as `-fJ`. */
  def argumentWith(letter: OutputLetter): String = flag + letter.character

  def outputLetterSetsText: String = EnglishList.ofAlternatives(outputLetterSets.map(OutputArgumentKind.textOf))
}

private[mill] object OutputArgumentKind {

  private def textOf(outputLetters: Set[OutputLetter]): String =
    if (outputLetters.isEmpty)
      "no output letter"
    else
      OutputLetter.values.filter(outputLetters.contains).map(_.character.toString).mkString(" with ")
}
