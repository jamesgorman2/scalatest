package org.scalatest.arguments

import org.scalatest.arguments.GraphicReporterArgument.Parser.flag
import org.scalatest.tools.{
  PresentAllDurations,
  PresentFilePathname,
  PresentFullStackTraces,
  PresentShortStackTraces,
  PresentUnformatted,
  PresentWithoutColor,
  ReporterConfigParam
}

case class GraphicReporterArgument(configuration: Seq[ReporterConfigParam]) extends Argument {
  lazy val args: Seq[String] = Seq(flag + ReporterConfigParams.characters(configuration))
}

object GraphicReporterArgument {

  class Parser(rejectsTestEventLog: Boolean = true) extends PrefixMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(value: String, followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      if (parsedArguments.graphicReporterArgument.isDefined)
        ArgumentParser.invalid(flag, Seq(value), s"Only one $flag allowed")
      else
        ReporterConfigParams.parse(flag, value, unsupported(flag + value)) match {
          case Right(_) if rejectsTestEventLog && parsedArguments.testEventLogFileArgument.isDefined =>
            ArgumentParser.invalid(flag, Seq(value), Parser.withTestEventLogMessage)
          case Right(configuration) =>
            Some(parsedArguments.copy(graphicReporterArgument = Some(GraphicReporterArgument(configuration))) -> followingArguments)
          case Left(failure) =>
            failure
        }

    private def unsupported(argument: String): Seq[(ReporterConfigParam, String)] =
      Seq(
        PresentShortStackTraces ->
          s"Cannot specify an S (present short stack traces) configuration parameter for the graphic reporter (because it shows them anyway): $argument",
        PresentFullStackTraces ->
          s"Cannot specify an F (present full stack traces) configuration parameter for the graphic reporter (because it shows them anyway): $argument",
        PresentWithoutColor ->
          s"Cannot specify a W (present without color) configuration parameter for the graphic reporter: $argument",
        PresentAllDurations ->
          s"Cannot specify a D (present all durations) configuration parameter for the graphic reporter (because it shows them all anyway): $argument",
        PresentUnformatted ->
          s"Cannot specify a U (present unformatted) configuration parameter for the graphic reporter: $argument",
        PresentFilePathname ->
          s"Cannot specify a V (present file pathname) configuration parameter for the graphic reporter: $argument",
      )
  }

  object Parser {
    val flag: String = "-g"

    val withTestEventLogMessage: String = s"The graphic reporter ($flag) is not supported with ${TestEventLogFileArgument.Parser.flag}."
  }
}
