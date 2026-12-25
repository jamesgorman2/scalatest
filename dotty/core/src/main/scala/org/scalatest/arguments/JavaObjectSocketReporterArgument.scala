package org.scalatest.arguments

import org.scalatest.arguments.JavaObjectSocketReporterArgument.Parser.flag

object JavaObjectSocketReporterArgument {

  def from(address: Address): SocketReporterArgument = SocketReporterArgument(flag, Seq(address))

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      Address.parse(
        flag,
        followingArguments,
        address => parsedArguments.copy(
          javaObjectSocketReporterArgument = parsedArguments.javaObjectSocketReporterArgument
            .map(_.append(address))
            .orElse(Some(JavaObjectSocketReporterArgument.from(address))))
      )
  }

  object Parser {
    val flag: String = "-K"
  }
}
