package org.scalatest.arguments

import org.scalatest.arguments.ChosenStyleArgument.Parser.flag

case class ChosenStyleArgument(styles: Seq[String]) extends Argument {
  lazy val args: Seq[String] = styles.flatMap(Seq(flag, _))

  private def append(style: String): ChosenStyleArgument = ChosenStyleArgument(styles :+ style)
}

object ChosenStyleArgument {

  def from(style: String): ChosenStyleArgument = ChosenStyleArgument(Seq(style))

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      followingArguments match {
        case style +: tail =>
          Some(
            parsedArguments.copy(
              chosenStyleArgument = parsedArguments.chosenStyleArgument
                .map(_.append(style))
                .orElse(Some(ChosenStyleArgument.from(style)))) ->
              tail
          )
        case _ =>
          ArgumentParser.invalid(flag, Seq.empty, s"Last element must be a style name, not a $flag.")
      }
  }

  object Parser {
    val flag: String = "-y"
  }
}
