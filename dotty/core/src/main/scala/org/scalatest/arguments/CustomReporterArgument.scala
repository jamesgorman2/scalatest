package org.scalatest.arguments

import org.scalatest.arguments.CustomReporterArgument.Parser.flag
import org.scalatest.tools.{
  PresentAllDurations,
  PresentFilePathname,
  PresentFullStackTraces,
  PresentShortStackTraces,
  PresentUnformatted,
  PresentWithoutColor,
  ReporterConfigParam
}

case class CustomReporterArgument(reporters: Seq[CustomReporterArgument.Reporter]) extends Argument {
  lazy val args: Seq[String] = reporters.flatMap(_.args)

  private def append(reporter: CustomReporterArgument.Reporter): CustomReporterArgument = CustomReporterArgument(reporters :+ reporter)
}

object CustomReporterArgument {

  case class Reporter(configuration: Seq[ReporterConfigParam], className: String) {
    def args: Seq[String] = Seq(flag + ReporterConfigParams.characters(configuration), className)
  }

  def from(reporter: Reporter): CustomReporterArgument = CustomReporterArgument(Seq(reporter))

  class Parser extends PrefixMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(value: String, followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      followingArguments match {
        case className +: _ if ArgumentParser.isTooShort(className) =>
          ArgumentParser.tooShort(flag, flag + value, Seq(className))
        case className +: tail =>
          ReporterConfigParams.parse(flag, value, unsupported(s"$flag$value $className")) match {
            case Right(configuration) =>
              val reporter = Reporter(configuration, className)
              Some(
                parsedArguments.copy(
                  customReporterArgument = parsedArguments.customReporterArgument
                    .map(_.append(reporter))
                    .orElse(Some(CustomReporterArgument.from(reporter)))) ->
                  tail
              )
            case Left(failure) =>
              failure
          }
        case _ =>
          ArgumentParser.invalid(flag, Seq.empty, s"$flag needs to be followed by a reporter class name arg: ")
      }

    private def unsupported(arguments: String): Seq[(ReporterConfigParam, String)] =
      Seq(
        PresentShortStackTraces ->
          s"Cannot specify an S (present short stack traces) configuration parameter for a custom reporter: $arguments",
        PresentFullStackTraces ->
          s"Cannot specify an F (present full stack traces) configuration parameter for a custom reporter: $arguments",
        PresentWithoutColor ->
          s"Cannot specify a W (without color) configuration parameter for a custom reporter: $arguments",
        PresentAllDurations ->
          s"Cannot specify a D (present all durations) configuration parameter for a custom reporter: $arguments",
        PresentUnformatted ->
          s"Cannot specify a U (present unformatted) configuration parameter for a custom reporter: $arguments",
        PresentFilePathname ->
          s"Cannot specify a V (present file pathname) configuration parameter for a custom reporter: $arguments",
      )
  }

  object Parser {
    val flag: String = "-C"
  }
}
