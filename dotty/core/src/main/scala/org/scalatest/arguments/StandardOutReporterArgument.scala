package org.scalatest.arguments

import org.scalatest.arguments.StandardOutReporterArgument.Parser.flag

case class StandardOutReporterArgument(configuration: ReporterConfiguration) extends Argument {
  lazy val args: Seq[String] = Seq(flag + configuration.characters)
}

object StandardOutReporterArgument {

  class Parser(ignoresRepeats: Boolean = false) extends StandardStreamReporterParser(ignoresRepeats) {
    val flag: String = Parser.flag

    override protected def isDefinedIn(parsedArguments: Arguments.Parsed): Boolean = parsedArguments.standardOutReporterArgument.isDefined

    override protected def withConfiguration(parsedArguments: Arguments.Parsed, configuration: ReporterConfiguration): Arguments.Parsed =
      parsedArguments.copy(standardOutReporterArgument = Some(StandardOutReporterArgument(configuration)))
  }

  object Parser {
    val flag: String = "-o"
  }
}
