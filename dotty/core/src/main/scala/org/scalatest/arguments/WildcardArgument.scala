package org.scalatest.arguments

import org.scalatest.arguments.WildcardArgument.Parser.flag

case class WildcardArgument(packageNames: Seq[String]) extends Argument {
  lazy val args: Seq[String] = packageNames.flatMap(Seq(flag, _))

  private def append(packageName: String): WildcardArgument = WildcardArgument(packageNames :+ packageName)
}

object WildcardArgument {

  def from(packageName: String): WildcardArgument = WildcardArgument(Seq(packageName))

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      SuiteOrPackageName.parse(
        flag,
        followingArguments,
        packageName => parsedArguments.copy(
          wildcardArgument = parsedArguments.wildcardArgument
            .map(_.append(packageName))
            .orElse(Some(WildcardArgument.from(packageName))))
      )
  }

  object Parser {
    val flag: String = "-w"
  }
}
