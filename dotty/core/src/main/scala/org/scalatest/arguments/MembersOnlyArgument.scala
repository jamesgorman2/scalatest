package org.scalatest.arguments

import org.scalatest.arguments.MembersOnlyArgument.Parser.flag

case class MembersOnlyArgument(packageNames: Seq[String]) extends Argument {
  lazy val args: Seq[String] = packageNames.flatMap(Seq(flag, _))

  private def append(packageName: String): MembersOnlyArgument = MembersOnlyArgument(packageNames :+ packageName)
}

object MembersOnlyArgument {

  def from(packageName: String): MembersOnlyArgument = MembersOnlyArgument(Seq(packageName))

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      SuiteOrPackageName.parse(
        flag,
        followingArguments,
        packageName => parsedArguments.copy(
          membersOnlyArgument = parsedArguments.membersOnlyArgument
            .map(_.append(packageName))
            .orElse(Some(MembersOnlyArgument.from(packageName))))
      )
  }

  object Parser {
    val flag: String = "-m"
  }
}
