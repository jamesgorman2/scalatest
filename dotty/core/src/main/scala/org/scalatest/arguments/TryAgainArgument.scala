package org.scalatest.arguments

import org.scalatest.arguments.TryAgainArgument.Parser.flag

case class TryAgainArgument(fileNames: Seq[String]) extends Argument {
  lazy val args: Seq[String] = fileNames.flatMap(Seq(flag, _))

  private def append(fileName: String): TryAgainArgument = TryAgainArgument(fileNames :+ fileName)
}

object TryAgainArgument {

  def from(fileName: String): TryAgainArgument = TryAgainArgument(Seq(fileName))

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      followingArguments match {
        case fileName +: tail =>
          Some(
            parsedArguments.copy(
              tryAgainArgument = parsedArguments.tryAgainArgument
                .map(_.append(fileName))
                .orElse(Some(TryAgainArgument.from(fileName)))) ->
              tail
          )
        case _ =>
          ArgumentParser.invalid(flag, Seq.empty, s"$flag argument must be followed by a file name")
      }
  }

  object Parser {
    val flag: String = "-A"
  }
}
