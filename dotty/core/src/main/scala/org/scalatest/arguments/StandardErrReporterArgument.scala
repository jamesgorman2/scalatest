package org.scalatest.arguments

import org.scalatest.arguments.StandardErrReporterArgument.Parser.flag

case class StandardErrReporterArgument(configuration: ReporterConfiguration) extends Argument {
  lazy val args: Seq[String] = Seq(flag + configuration.characters)
}

object StandardErrReporterArgument {

  class Parser(ignoresRepeats: Boolean = false) extends StandardStreamReporterParser(ignoresRepeats) {
    val flag: String = Parser.flag

    override protected def isDefinedIn(parsedArguments: Arguments.Parsed): Boolean = parsedArguments.standardErrReporterArgument.isDefined

    override protected def withConfiguration(parsedArguments: Arguments.Parsed, configuration: ReporterConfiguration): Arguments.Parsed =
      parsedArguments.copy(standardErrReporterArgument = Some(StandardErrReporterArgument(configuration)))
  }

  object Parser {
    val flag: String = "-e"
  }
}
