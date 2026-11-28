package org.scalatest.mill

import org.scalatest.mill.OutputLetter.HumanReadable
import org.scalatest.mill.OutputLetter.Json
import org.scalatest.mill.OutputLetter.Progress

/** The kind of an output argument: an `-o`, which names stdout, or an `-f`, which names the file at the path after it. */
private[mill] enum OutputArgumentKind(flag: String, outputLetterSets: Set[Set[OutputLetter]]) {
  case Stdout extends OutputArgumentKind("-o", Set(Set.empty, Set(HumanReadable), Set(Progress), Set(HumanReadable, Progress)))
  case File extends OutputArgumentKind("-f", Set(Set(Json), Set(HumanReadable), Set(Progress), Set(HumanReadable, Progress)))

  /** The characters of an argument of this kind, or `None` where the argument is not one of this kind that the test command takes. */
  def unapply(argument: String): Option[OutputCharacters] =
    Option
      .when(argument.startsWith(flag))(argument.drop(flag.length))
      .flatMap(OutputCharacters.from)
      .filter(characters => outputLetterSets.contains(characters.outputLetters))
}
