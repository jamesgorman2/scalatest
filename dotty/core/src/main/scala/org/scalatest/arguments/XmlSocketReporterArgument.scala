package org.scalatest.arguments

import org.scalatest.arguments.XmlSocketReporterArgument.Parser.flag

object XmlSocketReporterArgument {

  def from(address: Address): SocketReporterArgument = SocketReporterArgument(flag, Seq(address))

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      Address.parse(
        flag,
        followingArguments,
        address => parsedArguments.copy(
          xmlSocketReporterArgument = parsedArguments.xmlSocketReporterArgument
            .map(_.append(address))
            .orElse(Some(XmlSocketReporterArgument.from(address))))
      )
  }

  object Parser {
    val flag: String = "-k"
  }
}
