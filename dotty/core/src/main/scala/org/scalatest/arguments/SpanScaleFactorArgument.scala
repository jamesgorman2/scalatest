package org.scalatest.arguments

import org.scalatest.arguments.SpanScaleFactorArgument.Parser.flag

case class SpanScaleFactorArgument(factor: Double) extends Argument {
  lazy val args: Seq[String] = Seq(flag, factor.toString)
}

object SpanScaleFactorArgument {

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      SingleNumber.parse(
        flag,
        followingArguments,
        parsedArguments.spanScaleFactorArgument.isDefined,
        _.toDouble,
        number => parsedArguments.copy(spanScaleFactorArgument = Some(SpanScaleFactorArgument(number)))
      )
  }

  object Parser {
    val flag: String = "-F"
  }
}
