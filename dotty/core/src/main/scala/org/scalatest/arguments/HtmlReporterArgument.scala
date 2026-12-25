package org.scalatest.arguments

import org.scalatest.arguments.HtmlReporterArgument.Parser.{ cssFlag, flag }
import org.scalatest.tools.ReporterConfigParam

case class HtmlReporterArgument(reporters: Seq[HtmlReporterArgument.Reporter]) extends Argument {
  lazy val args: Seq[String] = reporters.flatMap(_.args)

  private def append(reporter: HtmlReporterArgument.Reporter): HtmlReporterArgument = HtmlReporterArgument(reporters :+ reporter)
}

object HtmlReporterArgument {

  case class Reporter(configuration: Seq[ReporterConfigParam], directory: String, cssFileName: Option[String]) {
    def args: Seq[String] =
      Seq(flag + ReporterConfigParams.characters(configuration), directory) ++ cssFileName.map(Seq(cssFlag, _)).toSeq.flatten
  }

  def from(reporter: Reporter): HtmlReporterArgument = HtmlReporterArgument(Seq(reporter))

  class Parser extends PrefixMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(value: String, followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      followingArguments match {
        case directory +: `cssFlag` +: afterCssFlag =>
          val values = Seq(directory, cssFlag) ++ afterCssFlag.take(1)
          afterCssFlag match {
            case _ if values.exists(ArgumentParser.isTooShort) =>
              ArgumentParser.tooShort(flag, flag + value, values)
            case cssPath +: tail =>
              withReporter(parsedArguments, value, directory, Some(cssPath), tail)
            case _ =>
              ArgumentParser.invalid(flag, values, s"$cssFlag needs to be followed by a file name arg: ")
          }
        case directory +: _ if ArgumentParser.isTooShort(directory) =>
          ArgumentParser.tooShort(flag, flag + value, Seq(directory))
        case directory +: tail =>
          withReporter(parsedArguments, value, directory, None, tail)
        case _ =>
          ArgumentParser.invalid(flag, Seq.empty, s"$flag needs to be followed by a directory name arg: ")
      }

    private def withReporter(
      parsedArguments: Arguments.Parsed,
      characters:      String,
      directory:       String,
      cssFileName:     Option[String],
      remaining:       RawArguments
    ): ArgumentParseResult =
      ReporterConfigParams.parse(flag, characters, Seq.empty) match {
        case Right(configuration) =>
          val reporter = Reporter(configuration, directory, cssFileName)
          Some(
            parsedArguments.copy(
              htmlReporterArgument = parsedArguments.htmlReporterArgument
                .map(_.append(reporter))
                .orElse(Some(HtmlReporterArgument.from(reporter)))) ->
              remaining
          )
        case Left(failure) =>
          failure
      }
  }

  object Parser {
    val flag: String = "-h"
    val cssFlag: String = "-Y"
  }
}
