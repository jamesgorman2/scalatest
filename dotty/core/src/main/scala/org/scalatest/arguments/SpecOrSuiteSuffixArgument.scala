package org.scalatest.arguments

import org.scalatest.arguments.SpecOrSuiteSuffixArgument.Parser.flag

case class SpecOrSuiteSuffixArgument() extends Argument {
  lazy val args: Seq[String] = Seq(flag)
}

object SpecOrSuiteSuffixArgument {

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      Some(parsedArguments.copy(specOrSuiteSuffixArgument = Some(SpecOrSuiteSuffixArgument())) -> followingArguments)
  }

  object Parser {
    val flag: String = "-Q"
  }
}
