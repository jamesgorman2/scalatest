package org.scalatest.arguments

import org.scalatest.arguments.FileReporterArgument.Parser.flag

case class FileReporterArgument(reporters: Seq[FileReporterArgument.Reporter]) extends Argument {
  lazy val args: Seq[String] = reporters.flatMap(_.args)

  private def append(reporter: FileReporterArgument.Reporter): FileReporterArgument = FileReporterArgument(reporters :+ reporter)
}

object FileReporterArgument {

  case class Reporter(configuration: ReporterConfiguration, fileName: String) {
    def args: Seq[String] = Seq(flag + configuration.characters, fileName)
  }

  def from(reporter: Reporter): FileReporterArgument = FileReporterArgument(Seq(reporter))

  class Parser extends PrefixMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(value: String, followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      followingArguments match {
        case fileName +: _ if ArgumentParser.isTooShort(fileName) =>
          ArgumentParser.tooShort(flag, flag + value, Seq(fileName))
        case fileName +: tail =>
          ReporterConfiguration.from(flag, value) match {
            case Right(configuration) =>
              val reporter = Reporter(configuration, fileName)
              Some(
                parsedArguments.copy(
                  fileReporterArgument = parsedArguments.fileReporterArgument
                    .map(_.append(reporter))
                    .orElse(Some(FileReporterArgument.from(reporter)))
                ) ->
                  tail
              )
            case Left(failure) =>
              failure
          }
        case _ =>
          ArgumentParser.invalid(flag, Seq.empty, s"$flag needs to be followed by a file name arg: ")
      }
  }

  object Parser {
    val flag: String = "-f"
  }
}
