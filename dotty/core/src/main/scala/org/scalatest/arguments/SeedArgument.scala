package org.scalatest.arguments

import org.scalatest.arguments.SeedArgument.Parser.flag

case class SeedArgument(seed: Long) extends Argument {
  lazy val args: Seq[String] = Seq(flag, seed.toString)
}

object SeedArgument {

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      SingleNumber.parse(
        flag,
        followingArguments,
        parsedArguments.seedArgument.isDefined,
        _.toLong,
        number => parsedArguments.copy(seedArgument = Some(SeedArgument(number)))
      )
  }

  object Parser {
    val flag: String = "-S"
  }
}
