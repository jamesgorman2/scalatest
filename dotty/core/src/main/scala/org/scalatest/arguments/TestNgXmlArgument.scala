package org.scalatest.arguments

import org.scalatest.arguments.TestNgXmlArgument.Parser.flag

case class TestNgXmlArgument(fileNames: Seq[String]) extends Argument {
  lazy val args: Seq[String] = fileNames.flatMap(Seq(flag, _))

  private def append(fileName: String): TestNgXmlArgument = TestNgXmlArgument(fileNames :+ fileName)
}

object TestNgXmlArgument {

  def from(fileName: String): TestNgXmlArgument = TestNgXmlArgument(Seq(fileName))

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      SuiteOrPackageName.parse(
        flag,
        followingArguments,
        fileName => parsedArguments.copy(
          testNgXmlArgument = parsedArguments.testNgXmlArgument
            .map(_.append(fileName))
            .orElse(Some(TestNgXmlArgument.from(fileName))))
      )
  }

  object Parser {
    val flag: String = "-b"
  }
}
