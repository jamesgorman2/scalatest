package org.scalatest.arguments

import org.scalatest.arguments.SuiteAndTestSelectionArgument.{ TestNameParser, TestNameSubstringParser, TestSelector }
import org.scalatest.arguments.SuiteTestArgument.Parser.flag
import org.scalatest.arguments.SuiteTestArgument.SuiteTest

case class SuiteTestArgument(tests: Seq[SuiteTest]) extends Argument {
  lazy val args: Seq[String] = tests.flatMap(_.args)

  private def append(test: SuiteTest): SuiteTestArgument = SuiteTestArgument(tests :+ test)
}

object SuiteTestArgument {

  case class SuiteTest(suiteClassName: String, test: TestSelector) {
    def args: Seq[String] = Seq(flag, suiteClassName) ++ test.args
  }

  def from(test: SuiteTest): SuiteTestArgument = SuiteTestArgument(Seq(test))

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      followingArguments match {
        case suite +: _ if suite.startsWith("-") =>
          ArgumentParser.invalid(flag, Seq(suite), s"Expecting a suite class name to follow $flag, but got [$suite]")
        case suite +: TestNameParser.flag +: following =>
          parseTest(suite, TestNameParser.flag, "test name", TestSelector.Name.apply, following, parsedArguments)
        case suite +: TestNameSubstringParser.flag +: following =>
          parseTest(suite, TestNameSubstringParser.flag, "test name substring", TestSelector.NameSubstring.apply, following, parsedArguments)
        case suite +: other +: _ =>
          ArgumentParser.invalid(flag, Seq(suite, other), s"Expecting ${Parser.selectorFlags} to follow $flag $suite, but got [$other]")
        case suite +: _ =>
          ArgumentParser.invalid(flag, Seq(suite), s"argument $flag $suite must be followed by ${Parser.selectorFlags}")
        case _ =>
          ArgumentParser.invalid(flag, Seq.empty, s"argument $flag must be followed by a suite class name")
      }

    private def parseTest(
      suite: String,
      selectorFlag: String,
      valueName: String,
      selectorOf: String => TestSelector,
      followingArguments: RawArguments,
      parsedArguments: Arguments.Parsed
    ): ArgumentParseResult =
      followingArguments match {
        case value +: tail =>
          val test = SuiteTest(suite, selectorOf(value))
          val argument = parsedArguments.suiteTestArgument.map(_.append(test)).getOrElse(SuiteTestArgument.from(test))
          Some(parsedArguments.copy(suiteTestArgument = Some(argument)) -> tail)
        case _ =>
          ArgumentParser.invalid(flag, Seq(suite, selectorFlag), s"argument $flag $suite $selectorFlag must be followed by a $valueName")
      }
  }

  object Parser {
    val flag: String = "--suite-test"

    private val selectorFlags: String = s"${TestNameParser.flag} or ${TestNameSubstringParser.flag}"
  }
}
