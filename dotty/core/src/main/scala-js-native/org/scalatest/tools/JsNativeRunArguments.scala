package org.scalatest.tools

import org.scalatest.arguments.{
  Argument,
  ArgumentParser,
  Arguments,
  IgnoredFlagParser,
  SingleArgumentParser,
  StandardOutReporterArgument,
  SuiteAndTestSelectionArgument,
  TestEventLogFileArgument,
  UnsupportedFlagParser,
  UnsupportedFlagPrefixParser
}
import org.scalatest.arguments.ReporterConfiguration.StackTraces
import org.scalatest.arguments.SuiteAndTestSelectionArgument.TestSelector
import sbt.testing.{ Selector, TestWildcardSelector, TestSelector => SbtTestSelector }

private[tools] final class JsNativeRunArguments(parsed: Arguments.Parsed) {

  def reporterArgs: List[String] = argsOf(parsed.standardOutReporterArgument)

  def suiteArgs: List[String] = argsOf(parsed.suiteAndTestSelectionArgument)

  def tagsToIncludeArgs: List[String] = argsOf(parsed.tagsToIncludeArgument)

  def tagsToExcludeArgs: List[String] = argsOf(parsed.tagsToExcludeArgument)

  def membersOnlyArgs: List[String] = argsOf(parsed.membersOnlyArgument)

  def wildcardArgs: List[String] = argsOf(parsed.wildcardArgument)

  def seedArgs: List[String] = argsOf(parsed.seedArgument)

  def configSet: Set[ReporterConfigParam] = configuration.toSet

  def presentAllDurations: Boolean = configuration.formatting.allDurations

  def presentInColor: Boolean = configuration.formatting.inColor

  def presentShortStackTraces: Boolean = configuration.formatting.stackTraces != StackTraces.Hidden

  def presentFullStackTraces: Boolean = configuration.formatting.stackTraces == StackTraces.Full

  def presentUnformatted: Boolean = configuration.formatting.unformatted

  def presentReminder: Boolean = configuration.reminder.isDefined

  def presentReminderWithShortStackTraces: Boolean = configuration.reminder.exists(_.stackTraces == StackTraces.Short)

  def presentReminderWithFullStackTraces: Boolean = configuration.reminder.exists(_.stackTraces == StackTraces.Full)

  def presentReminderWithoutCanceledTests: Boolean = configuration.reminder.exists(_.withoutCanceledTests)

  def presentFilePathname: Boolean = configuration.formatting.filePathname

  def presentJson: Boolean = configuration.formatting.json

  def seed: Option[Long] = parsed.seedArgument.map(_.seed)

  def tagsToInclude: Set[String] = parsed.tagsToIncludeArgument.map(_.tags).getOrElse(Set.empty)

  def tagsToExclude: Set[String] = parsed.tagsToExcludeArgument.map(_.tags).getOrElse(Set.empty)

  def membersOnly: List[String] = parsed.membersOnlyArgument.toList.flatMap(_.packageNames)

  def wildcard: List[String] = parsed.wildcardArgument.toList.flatMap(_.packageNames)

  def selectors: List[Selector] = parsed.suiteAndTestSelectionArgument.toList.flatMap(_.tests).map(selectorOf)

  private def configuration: org.scalatest.arguments.ReporterConfiguration =
    parsed.standardOutReporterArgument.fold(org.scalatest.arguments.ReporterConfiguration.default)(_.configuration)

  private def argsOf(argument: Option[Argument]): List[String] = argument.toList.flatMap(_.args)

  private def selectorOf(test: TestSelector): Selector =
    test match {
      case TestSelector.Name(name) => new SbtTestSelector(name)
      case TestSelector.NameSubstring(substring) => new TestWildcardSelector(substring)
    }
}

private[tools] object JsNativeRunArguments {

  private val suiteNotSupported: String =
    "Specifying a suite (-s <suite>) or nested suite (-i <nested suite>) is not supported when running ScalaTest from sbt; Please use sbt's test-only instead."

  private def notSupported(argument: String): String = "Argument not supported by ScalaTest-js: " + argument

  private val unsupportedFlags: Seq[String] = Seq("-A", "-b", "-F", "-j", "-k", "-K", "-M", "-R", "-T", "-u", "-W", "-y")

  private val unsupportedFlagPrefixes: Seq[String] = Seq("-C", "-D", "-e", "-f", "-g", "-h", "-P")

  private val overrides: Seq[SingleArgumentParser] =
    Seq[SingleArgumentParser](
      new UnsupportedFlagParser(SuiteAndTestSelectionArgument.SuiteParser.flag, suiteNotSupported),
      new UnsupportedFlagParser(SuiteAndTestSelectionArgument.NestedSuiteParser.flag, suiteNotSupported),
      new SuiteAndTestSelectionArgument.TestNameParser(checksStandaloneName = false),
      new SuiteAndTestSelectionArgument.TestNameSubstringParser(checksStandaloneName = false),
      new IgnoredFlagParser("-q", valueCount = 1),
      new IgnoredFlagParser("-Q", valueCount = 0),
      new JsNativeStandardOutReporterParser
    ) ++
      unsupportedFlags.map(flag => new UnsupportedFlagParser(flag, notSupported(flag))) ++
      unsupportedFlagPrefixes.map(flag => new UnsupportedFlagPrefixParser(flag, notSupported))

  private final class JsNativeStandardOutReporterParser extends StandardOutReporterArgument.Parser {

    override protected def repeatMessage: String = "Only one -o can be passed in as test argument."
  }

  val argumentParser: ArgumentParser = ArgumentParser.default.without("-c", "-p", "-r", TestEventLogFileArgument.Parser.flag).overriddenBy(overrides*)

  def parse(args: Array[String]): JsNativeRunArguments =
    argumentParser.split(args.toSeq) match {
      case parsed: Arguments.Parsed => new JsNativeRunArguments(parsed)
      case invalid: Arguments.Invalid => throw new IllegalArgumentException(invalid.message)
      case Arguments.Unrecognised(argument) => throw new IllegalArgumentException("Argument unrecognized by ScalaTest's Runner: " + argument)
    }
}
