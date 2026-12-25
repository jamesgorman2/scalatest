package org.scalatest.arguments

import org.scalatest.arguments.SuiteAndTestSelectionArgument.{ NestedSuite, Suite, TestSelector }

case class SuiteAndTestSelectionArgument(tests: Seq[TestSelector], suites: Seq[Suite]) extends Argument {
  // The runner attaches every -t and -z that follows a -s, wherever other flags fall between them, so the standalone
  // tests render ahead of the suites to stay standalone.
  lazy val args: Seq[String] = tests.flatMap(_.args) ++ suites.flatMap(_.args)

  def withSuite(suite: Suite): SuiteAndTestSelectionArgument = copy(suites = suites :+ suite)

  private def withNestedSuite(nestedSuite: NestedSuite): Option[SuiteAndTestSelectionArgument] =
    suites.lastOption.map(suite => copy(suites = suites.init :+ suite.withNestedSuite(nestedSuite)))

  def withTest(test: TestSelector): SuiteAndTestSelectionArgument =
    suites.lastOption match {
      case Some(suite) => copy(suites = suites.init :+ suite.withTest(test))
      case None => copy(tests = tests :+ test)
    }
}

object SuiteAndTestSelectionArgument {

  enum TestSelector {
    case Name(name: String)
    case NameSubstring(substring: String)

    def args: Seq[String] =
      this match {
        case TestSelector.Name(name) => Seq(TestNameParser.flag, name)
        case TestSelector.NameSubstring(substring) => Seq(TestNameSubstringParser.flag, substring)
      }
  }

  case class NestedSuite(id: String, tests: Seq[TestSelector]) {
    def args: Seq[String] = Seq(NestedSuiteParser.flag, id) ++ tests.flatMap(_.args)

    def withTest(test: TestSelector): NestedSuite = copy(tests = tests :+ test)
  }

  case class Suite(name: String, tests: Seq[TestSelector], nestedSuites: Seq[NestedSuite]) {
    def args: Seq[String] = Seq(SuiteParser.flag, name) ++ tests.flatMap(_.args) ++ nestedSuites.flatMap(_.args)

    def withNestedSuite(nestedSuite: NestedSuite): Suite = copy(nestedSuites = nestedSuites :+ nestedSuite)

    def withTest(test: TestSelector): Suite =
      nestedSuites.lastOption match {
        case Some(nestedSuite) => copy(nestedSuites = nestedSuites.init :+ nestedSuite.withTest(test))
        case None => copy(tests = tests :+ test)
      }
  }

  private def notANameMessage(flag: String, value: String): String = s"Expecting a name to follow $flag, but got [$value]"

  private def missingNameMessage(flag: String): String = s"argument $flag must be followed by a name"

  val empty: SuiteAndTestSelectionArgument = SuiteAndTestSelectionArgument(Seq.empty, Seq.empty)

  private def selectionOf(parsedArguments: Arguments.Parsed): SuiteAndTestSelectionArgument =
    parsedArguments.suiteAndTestSelectionArgument.getOrElse(empty)

  private def withSelection(parsedArguments: Arguments.Parsed, selection: SuiteAndTestSelectionArgument): Arguments.Parsed =
    parsedArguments.copy(suiteAndTestSelectionArgument = Some(selection))

  class SuiteParser extends FlagMatchingParser {
    val flag: String = SuiteParser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      followingArguments match {
        case name +: _ if name.startsWith("-") =>
          ArgumentParser.invalid(flag, Seq(name), notANameMessage(flag, name))
        case name +: tail =>
          val suite = Suite(name, Seq.empty, Seq.empty)
          Some(withSelection(parsedArguments, selectionOf(parsedArguments).withSuite(suite)) -> tail)
        case _ =>
          ArgumentParser.invalid(flag, Seq.empty, missingNameMessage(flag))
      }
  }

  object SuiteParser {
    val flag: String = "-s"
  }

  class NestedSuiteParser extends FlagMatchingParser {
    val flag: String = NestedSuiteParser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult = {
      val selection = selectionOf(parsedArguments)
      followingArguments match {
        case _ if selection.suites.isEmpty =>
          ArgumentParser.invalid(flag, followingArguments.take(1), s"$flag argument must follow a ${SuiteParser.flag}")
        case id +: tail =>
          selection.withNestedSuite(NestedSuite(id, Seq.empty)).map(updated => withSelection(parsedArguments, updated) -> tail)
        case _ =>
          ArgumentParser.missingValue(flag, "suite id")
      }
    }
  }

  object NestedSuiteParser {
    val flag: String = "-i"
  }

  abstract class TestSelectorParser(valueName: String, selectorOf: String => TestSelector, checksStandaloneName: Boolean)
    extends FlagMatchingParser {

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult = {
      val selection = selectionOf(parsedArguments)
      followingArguments match {
        // The runner checks the value of a standalone test only, and takes any value that follows a suite.
        case value +: _ if checksStandaloneName && value.startsWith("-") && selection.suites.isEmpty =>
          ArgumentParser.invalid(flag, Seq(value), notANameMessage(flag, value))
        case value +: tail =>
          Some(withSelection(parsedArguments, selection.withTest(selectorOf(value))) -> tail)
        case _ if selection.suites.isEmpty =>
          ArgumentParser.invalid(flag, Seq.empty, missingNameMessage(flag))
        case _ =>
          ArgumentParser.missingValue(flag, valueName)
      }
    }
  }

  class TestNameParser(checksStandaloneName: Boolean = true)
    extends TestSelectorParser("test name", TestSelector.Name.apply, checksStandaloneName) {
    val flag: String = TestNameParser.flag
  }

  object TestNameParser {
    val flag: String = "-t"
  }

  class TestNameSubstringParser(checksStandaloneName: Boolean = true)
    extends TestSelectorParser("test name substring", TestSelector.NameSubstring.apply, checksStandaloneName) {
    val flag: String = TestNameSubstringParser.flag
  }

  object TestNameSubstringParser {
    val flag: String = "-z"
  }
}
