package org.scalatest.arguments

import org.scalatest.arguments.RunpathArgument.Parser.flag

case class RunpathArgument(paths: Seq[String]) extends Argument {
  lazy val args: Seq[String] = QuotedValueList.args(flag, paths)

  private def append(newPaths: Seq[String]): RunpathArgument = RunpathArgument(paths ++ newPaths)
}

object RunpathArgument {

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      QuotedValueList.parse(
        flag,
        "runpath",
        followingArguments,
        paths => parsedArguments.copy(runpathArgument =
          parsedArguments.runpathArgument.map(_.append(paths))
            .orElse(Some(RunpathArgument(paths)))
        )
      )
  }

  object Parser {
    val flag: String = "-R"
  }
}
