package org.scalatest.arguments

abstract class StandardStreamReporterParser(ignoresRepeats: Boolean) extends PrefixMatchingParser {

  protected def isDefinedIn(parsedArguments: Arguments.Parsed): Boolean

  protected def withConfiguration(parsedArguments: Arguments.Parsed, configuration: ReporterConfiguration): Arguments.Parsed

  protected def repeatMessage: String = s"Only one $flag allowed"

  override protected def parse(value: String, followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
    if (isDefinedIn(parsedArguments) && ignoresRepeats)
      Some(parsedArguments -> followingArguments)
    else if (isDefinedIn(parsedArguments))
      ArgumentParser.invalid(flag, Seq(value), repeatMessage)
    else
      ReporterConfiguration.from(flag, value) match {
        case Right(configuration) => Some(withConfiguration(parsedArguments, configuration) -> followingArguments)
        case Left(failure) => failure
      }
}
