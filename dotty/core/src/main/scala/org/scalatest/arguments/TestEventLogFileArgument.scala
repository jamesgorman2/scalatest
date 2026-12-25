package org.scalatest.arguments

import org.scalatest.arguments.TestEventLogFileArgument.Parser.flag

case class TestEventLogFileArgument(fileName: String) extends Argument {
  lazy val args: Seq[String] = Seq(flag, fileName)
}

object TestEventLogFileArgument {

  class Parser(rejectsGraphicReporter: Boolean = true) extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      followingArguments match {
        case fileName +: _ if parsedArguments.testEventLogFileArgument.isDefined =>
          ArgumentParser.invalid(flag, Seq(fileName), s"Only one $flag allowed")
        case fileName +: _ if rejectsGraphicReporter && parsedArguments.graphicReporterArgument.isDefined =>
          ArgumentParser.invalid(flag, Seq(fileName), GraphicReporterArgument.Parser.withTestEventLogMessage)
        case fileName +: tail =>
          Some(parsedArguments.copy(testEventLogFileArgument = Some(TestEventLogFileArgument(fileName))) -> tail)
        case _ =>
          ArgumentParser.invalid(flag, Seq.empty, s"$flag must be followed by the path of the test event log file")
      }
  }

  object Parser {
    val flag: String = "--test-event-log"
  }
}
