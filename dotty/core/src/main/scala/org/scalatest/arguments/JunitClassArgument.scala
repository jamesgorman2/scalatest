package org.scalatest.arguments

import org.scalatest.arguments.JunitClassArgument.Parser.flag

case class JunitClassArgument(classNames: Seq[String]) extends Argument {
  lazy val args: Seq[String] = classNames.flatMap(Seq(flag, _))

  private def append(className: String): JunitClassArgument = JunitClassArgument(classNames :+ className)
}

object JunitClassArgument {

  def from(className: String): JunitClassArgument = JunitClassArgument(Seq(className))

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      SuiteOrPackageName.parse(
        flag,
        followingArguments,
        className => parsedArguments.copy(
          junitClassArgument = parsedArguments.junitClassArgument
            .map(_.append(className))
            .orElse(Some(JunitClassArgument.from(className))))
      )
  }

  object Parser {
    val flag: String = "-j"
  }
}
