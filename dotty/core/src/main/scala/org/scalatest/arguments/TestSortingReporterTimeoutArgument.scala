package org.scalatest.arguments

import org.scalatest.arguments.TestSortingReporterTimeoutArgument.Parser.flag

case class TestSortingReporterTimeoutArgument(seconds: Double) extends Argument {
  lazy val args: Seq[String] = Seq(flag, seconds.toString)
}

object TestSortingReporterTimeoutArgument {

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      SingleNumber.parse(
        flag,
        followingArguments,
        parsedArguments.testSortingReporterTimeoutArgument.isDefined,
        _.toDouble,
        number => parsedArguments.copy(testSortingReporterTimeoutArgument = Some(TestSortingReporterTimeoutArgument(number)))
      )
  }

  object Parser {
    val flag: String = "-T"
  }
}
