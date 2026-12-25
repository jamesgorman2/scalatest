package org.scalatest.arguments

import scala.annotation.tailrec

type RawArguments = Seq[String]
type ArgumentParseResult = Option[(Arguments, RawArguments)]

trait SingleArgumentParser {
  def flag: String

  def apply(rawArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult
}

trait PrefixMatchingParser extends SingleArgumentParser {
  def apply(rawArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult = rawArguments match {
    case head +: tail =>
      if (head.startsWith(flag)) parse(head.substring(flag.length), tail, parsedArguments)
      else None
    case _            => None
  }

  protected def parse(value: String, followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult
}

trait FlagMatchingParser extends SingleArgumentParser {
  val flag: String

  def apply(rawArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult = rawArguments match {
    case head +: tail => if (head == flag) parse(tail, parsedArguments) else None
    case _            => None
  }

  protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult
}

class ArgumentParser private(parsers: Seq[SingleArgumentParser], validation: Arguments.Parsed => Option[Arguments.Invalid]) {

  def this(parsers: SingleArgumentParser*) = this(parsers, _ => None)

  def overriddenBy(overrides: SingleArgumentParser*): ArgumentParser = new ArgumentParser(overrides ++ parsers, validation)

  def without(flags: String*): ArgumentParser = new ArgumentParser(parsers.filterNot(parser => flags.contains(parser.flag)), validation)

  /**
   * This parser, checking each record with `validation` once every argument is parsed, in place of any validation it
   * had. `validation` is for a rule about the record as a whole, not about any one argument.
   */
  def validatedBy(validation: Arguments.Parsed => Option[Arguments.Invalid]): ArgumentParser = new ArgumentParser(parsers, validation)

  def split(rawArguments: RawArguments): Arguments = {
    @tailrec
    def loop(remaining: RawArguments, parsed: Arguments.Parsed): Arguments =
      if (remaining.isEmpty) validation(parsed).getOrElse(parsed)
      else {
        // Evaluates parsers lazily until the first one returns Some(...)
        parsers.iterator.flatMap(_(remaining, parsed)).nextOption() match {
          case Some((newParsed: Arguments.Parsed, newRemaining)) =>
            loop(newRemaining, newParsed)
          case Some((error: Arguments, _))                       =>
            error
          case None                                              =>
            Arguments.Unrecognised(remaining.head)
        }
      }

    loop(rawArguments, Arguments.Parsed())
  }

}

object ArgumentParser {

  val default: ArgumentParser = new ArgumentParser(
    new ChosenStyleArgument.Parser(),
    new ConfigMapEntryArgument.Parser(),
    new CustomReporterArgument.Parser(),
    new FileReporterArgument.Parser(),
    new GraphicReporterArgument.Parser(),
    new HtmlReporterArgument.Parser(),
    new JavaObjectSocketReporterArgument.Parser(),
    new JunitClassArgument.Parser(),
    new JunitXmlReporterArgument.Parser(),
    new MembersOnlyArgument.Parser(),
    new MemoryReporterArgument.Parser(),
    new ParallelRunArgument.Parser(),
    new RunpathArgument.Parser(),
    new SeedArgument.Parser(),
    new SlowpokeArgument.Parser(),
    new SpanScaleFactorArgument.Parser(),
    new SpecOrSuiteSuffixArgument.Parser(),
    new StandardErrReporterArgument.Parser(),
    new StandardOutReporterArgument.Parser(),
    new SuiteAndTestSelectionArgument.NestedSuiteParser(),
    new SuiteAndTestSelectionArgument.SuiteParser(),
    new SuiteAndTestSelectionArgument.TestNameParser(),
    new SuiteAndTestSelectionArgument.TestNameSubstringParser(),
    new SuiteSuffixArgument.Parser(),
    new TagsToExcludeArgument.Parser(),
    new TagsToIncludeArgument.Parser(),
    new TestEventLogFileArgument.Parser(),
    new TestNgXmlArgument.Parser(),
    new TestSortingReporterTimeoutArgument.Parser(),
    new TryAgainArgument.Parser(),
    new WildcardArgument.Parser(),
    new XmlSocketReporterArgument.Parser(),
    new DeprecatedFlagParser("-c", ParallelRunArgument.Parser.flag),
    new DeprecatedFlagParser("-p", RunpathArgument.Parser.flag),
    new DeprecatedFlagParser("-r", CustomReporterArgument.Parser.flag),
  )

  def invalid(flag: String, values: Seq[String], message: String): ArgumentParseResult =
    Some((Arguments.Invalid(flag, values, message), Seq.empty))

  def missingValue(flag: String, value: String): ArgumentParseResult =
    invalid(flag, Seq.empty, s"Missing $value argument")

  def tooShort(flag: String, flagArgument: String, values: Seq[String]): ArgumentParseResult =
    invalid(flag, values, "an arg String was less than 2 in length: " + (flagArgument +: values).mkString("List(", ", ", ")"))

  def isTooShort(value: String): Boolean = value.length < 2
}
