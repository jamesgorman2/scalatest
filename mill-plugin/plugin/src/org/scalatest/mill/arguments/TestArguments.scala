package org.scalatest.mill.arguments

import org.scalatest.arguments.*
import org.scalatest.mill.ScalatestCommandException

private[mill] object TestArguments {

  val defaultParser: ArgumentParser =
    new ArgumentParser(
      new ConfigMapEntryArgument.Parser(),
      new MembersOnlyArgument.Parser(),
      new ParallelRunArgument.Parser(),
      new SeedArgument.Parser(),
      new SlowpokeArgument.Parser(),
      new SpanScaleFactorArgument.Parser(),
      new SuiteAndTestSelectionArgument.SuiteParser(),
      new SuiteAndTestSelectionArgument.TestNameParser(checksStandaloneName = false),
      new SuiteAndTestSelectionArgument.TestNameSubstringParser(checksStandaloneName = false),
      new TagsToExcludeArgument.Parser(),
      new TagsToIncludeArgument.Parser(),
      new TestSortingReporterTimeoutArgument.Parser(),
      new WildcardArgument.Parser()
    ).validatedBy(invalidParallelRun)

  /** Check arguments built without `defaultParser` as it checks those it parses. */
  def validate(arguments: Arguments.Parsed): Either[ScalatestCommandException, Unit] =
    invalidParallelRun(arguments)
      .orElse(invalidWhereParsed(arguments))
      .map(invalid => ScalatestCommandException.InvalidTestArgument(invalid.flag, invalid.values, invalid.message))
      .toLeft(())

  // The workers' `Framework` would reject suite sorting and a missing thread count only once they start, and with advice
  // about sbt.
  private def invalidParallelRun(arguments: Arguments.Parsed): Option[Arguments.Invalid] = {
    val flag = ParallelRunArgument.Parser.flag
    arguments.parallelRunArgument.collect {
      case argument if argument.sortsSuites =>
        Arguments.Invalid(flag, Seq.empty, s"${flag}S is not supported, give only a thread count, such as ${flag}4")
      case ParallelRunArgument(_, ParallelRunArgument.ThreadCount.Default) =>
        Arguments.Invalid(flag, Seq.empty, s"$flag must have a thread count, such as ${flag}4")
      case ParallelRunArgument(_, ParallelRunArgument.ThreadCount.Fixed(count)) if count < 1 =>
        Arguments.Invalid(flag, Seq(count.toString), s"$flag must have a thread count of one or more")
    }
  }

  private def invalidWhereParsed(arguments: Arguments.Parsed): Option[Arguments.Invalid] =
    defaultParser.split(arguments.args) match {
      case invalid: Arguments.Invalid => Some(invalid)
      case _ => None
    }

  extension (arguments: Arguments.Parsed) {

    /** The arguments that filter which tests run. */
    def testAndSuiteFilters: Seq[Argument] =
      Seq[Option[Argument]](
        arguments.wildcardArgument,
        arguments.membersOnlyArgument,
        arguments.suiteAndTestSelectionArgument,
        arguments.tagsToIncludeArgument,
        arguments.tagsToExcludeArgument,
      ).flatten

    /** The arguments that filter which tests run, as written on the command line. */
    def testAndSuiteFilterArgs: Seq[String] =
      testAndSuiteFilters.flatMap(_.args)

    /**
     * Take from the module each argument that `defaultParser` accepts and these arguments do not give. Two values of
     * one flag are not combined, except that:
     *  - `-D` is taken key by key, because each key is a setting of its own;
     *  - `-l` excludes the tags of both, so that excluding a tag never runs tests that the module excludes.
     *
     * `-w`, `-m` and `-s` are taken together or not at all, because ScalaTest runs the classes that any of them matches:
     * a module's `-w` would otherwise add classes to those a given `-s` chooses. `-t` and `-z` are likewise taken
     * together, whether or not they follow a `-s`. A module's `-t` or `-z` that follows a `-s` applies only to that
     * suite, so it is also dropped with the `-s`.
     */
    def mergeWith(moduleArguments: Arguments.Parsed): Arguments.Parsed = {
      val givesSuiteMatcher = SuiteMatchers.from(arguments).nonEmpty
      val suiteMatchersSource = if (givesSuiteMatcher) arguments else moduleArguments
      val selection = selectionIn(arguments)
      val moduleSelection = if (hasTestMatcher(selection)) withoutTestMatchers(selectionIn(moduleArguments)) else selectionIn(moduleArguments)
      arguments.copy(
        configMapEntryArgument = configMapEntriesOf(configMapIn(moduleArguments) ++ configMapIn(arguments)),
        membersOnlyArgument = suiteMatchersSource.membersOnlyArgument,
        parallelRunArgument = arguments.parallelRunArgument.orElse(moduleArguments.parallelRunArgument),
        seedArgument = arguments.seedArgument.orElse(moduleArguments.seedArgument),
        slowpokeArgument = arguments.slowpokeArgument.orElse(moduleArguments.slowpokeArgument),
        spanScaleFactorArgument = arguments.spanScaleFactorArgument.orElse(moduleArguments.spanScaleFactorArgument),
        suiteAndTestSelectionArgument = Some(
          SuiteAndTestSelectionArgument(
            tests = selection.tests ++ moduleSelection.tests,
            suites = if (givesSuiteMatcher) selection.suites else moduleSelection.suites
          )
        ),
        tagsToExcludeArgument = excludedTagsOf(excludedTagsIn(moduleArguments) ++ excludedTagsIn(arguments)),
        tagsToIncludeArgument = arguments.tagsToIncludeArgument.orElse(moduleArguments.tagsToIncludeArgument),
        testSortingReporterTimeoutArgument =
          arguments.testSortingReporterTimeoutArgument.orElse(moduleArguments.testSortingReporterTimeoutArgument),
        wildcardArgument = suiteMatchersSource.wildcardArgument
      )
    }
  }

  private def configMapIn(arguments: Arguments.Parsed): Map[String, String] =
    arguments.configMapEntryArgument.map(_.values).getOrElse(Map.empty)

  private def configMapEntriesOf(configMap: Map[String, String]): Option[ConfigMapEntryArgument] =
    Option.when(configMap.nonEmpty)(ConfigMapEntryArgument(configMap))

  private def excludedTagsIn(arguments: Arguments.Parsed): Set[String] =
    arguments.tagsToExcludeArgument.map(_.tags).getOrElse(Set.empty)

  private def excludedTagsOf(tags: Set[String]): Option[TagsToExcludeArgument] =
    Option.when(tags.nonEmpty)(TagsToExcludeArgument(tags))

  private def selectionIn(arguments: Arguments.Parsed): SuiteAndTestSelectionArgument =
    arguments.suiteAndTestSelectionArgument.getOrElse(SuiteAndTestSelectionArgument.empty)

  private def hasTestMatcher(selection: SuiteAndTestSelectionArgument): Boolean =
    selection.tests.nonEmpty || selection.suites.exists(_.tests.nonEmpty)

  private def withoutTestMatchers(selection: SuiteAndTestSelectionArgument): SuiteAndTestSelectionArgument =
    SuiteAndTestSelectionArgument(tests = Seq.empty, suites = selection.suites.map(_.copy(tests = Seq.empty, nestedSuites = Seq.empty)))
}
