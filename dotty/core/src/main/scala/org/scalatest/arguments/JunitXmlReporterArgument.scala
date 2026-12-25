package org.scalatest.arguments

import org.scalatest.arguments.JunitXmlReporterArgument.Parser.flag

case class JunitXmlReporterArgument(directories: Seq[String]) extends Argument {
  lazy val args: Seq[String] = directories.flatMap(Seq(flag, _))

  private def append(directory: String): JunitXmlReporterArgument = JunitXmlReporterArgument(directories :+ directory)
}

object JunitXmlReporterArgument {

  def from(directory: String): JunitXmlReporterArgument = JunitXmlReporterArgument(Seq(directory))

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      followingArguments match {
        case directory +: tail =>
          Some(
            parsedArguments.copy(
              junitXmlReporterArgument = parsedArguments.junitXmlReporterArgument
                .map(_.append(directory))
                .orElse(Some(JunitXmlReporterArgument.from(directory)))) ->
              tail
          )
        case _ =>
          ArgumentParser.invalid(flag, Seq.empty, s"$flag needs to be followed by a directory name arg: ")
      }
  }

  object Parser {
    val flag: String = "-u"
  }
}
