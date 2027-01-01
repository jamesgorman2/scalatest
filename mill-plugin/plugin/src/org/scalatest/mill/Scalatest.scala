package org.scalatest.mill

import org.scalatest.arguments.{Arguments as ScalaTestArguments, ConfigMapEntryArgument, MembersOnlyArgument, ParallelRunArgument, SeedArgument, SlowpokeArgument, SpanScaleFactorArgument, SuiteAndTestSelectionArgument, TagsToExcludeArgument, TagsToIncludeArgument, TestSortingReporterTimeoutArgument, WildcardArgument}
import org.scalatest.arguments.SuiteAndTestSelectionArgument.{Suite, TestSelector}
import org.scalatest.consolidation.{OutputFilter, OutputFormatting}
import org.scalatest.mill.arguments.{ConsolidationArguments, ConsolidationReporterArgument, FileOutputArgument, ModuleSelectorArgument}

// Only inline members name a Mill type, because the plugin's unit tests load these objects and classes without Mill on
// their classpath.
//
// Inline bodies call only public members. Each inline call is compiled into the build's own code, so a private member
// called from one would need a public accessor whose signature could then never change.

/** The values that a build uses to configure the plugin. */
object Scalatest {
  
  /** Build a `ConsolidatedTest` module's `arguments`, starting with `select`. `H`, `P` and `J` are the reporters. */
  object Consolidation {

    /** The reporter that writes human-readable output. */
    val H: HumanReadable = new HumanReadable(ConsolidationReporterArgument.HumanReadable(Set.empty, Set.empty))

    /** The reporter that writes progress output. */
    val P: Progress = new Progress(ConsolidationReporterArgument.Progress(Set.empty))

    /** The reporter that writes JSON output. */
    val J: Json = new Json(ConsolidationReporterArgument.Json(Set.empty))

    /** Start an argument value with the module selectors, such as `__.it`. */
    def select(first: String, rest: String*): Arguments =
      new Arguments(
        ConsolidationArguments(moduleSelectorArguments = moduleSelectorsFrom(first, rest)),
        Vector.empty,
        ScalaTestArguments.Parsed()
      )

    /** Start an argument value selecting the test modules, such as `core.it`. */
    inline def select(first: mill.javalib.TestModule, rest: mill.javalib.TestModule*): Arguments =
      select(first.moduleSegments.render, rest.map(_.moduleSegments.render)*)

    /**
     * A `ConsolidatedTest` module's arguments. Each call returns a new argument value and leaves this one unchanged.
     *
     * @param consolidationArguments   the arguments of `scalatest/test` itself, without the `-f`s that have no path
     * @param defaultPathFileReporters the reporter of each `-f` that has no path
     * @param testArguments            the test arguments
     */
    final class Arguments private[Consolidation] (
        consolidationArguments:   ConsolidationArguments,
        defaultPathFileReporters: Vector[FileReporterWithDefaultFile],
        testArguments:            ScalaTestArguments.Parsed
    ) {

      /** Add the module selectors, such as `__.it`. */
      def select(first: String, rest: String*): Arguments =
        withConsolidationArguments(_.withModuleSelectors(Consolidation.moduleSelectorsFrom(first, rest)))

      /** Add the test modules, such as `core.it`. */
      inline def select(first: mill.javalib.TestModule, rest: mill.javalib.TestModule*): Arguments =
        select(first.moduleSegments.render, rest.map(_.moduleSegments.render)*)

      /** Write nothing to the console. Fail if an earlier call has set the `-o`. */
      def o(): Arguments = withConsolidationArguments(_.withConsoleOutput(ConsolidationReporterArgument.Noop).toTry.get)

      /** Write to the console with the reporter. Fail if an earlier call has set the `-o`. */
      def o(reporter: ConsoleReporter): Arguments = withConsolidationArguments(_.withConsoleOutput(reporter.argument).toTry.get)

      /** Write nothing to the console. Fail if an earlier call has set the `-o`. */
      def stdoutReporter(): Arguments = o()

      /** Write to the console with the reporter. Fail if an earlier call has set the `-o`. */
      def stdoutReporter(reporter: ConsoleReporter): Arguments = o(reporter)

      /** Write to the file at the path with the reporter. A relative path resolves against the workspace root. */
      def f(reporter: FileReporter, path: String): Arguments =
        withConsolidationArguments(_.withFileOutput(reporter.argument, FileOutputArgument.filePathFrom(path).toTry.get))

      /** Write to the file at the path with the reporter. */
      inline def f(reporter: FileReporter, path: os.Path): Arguments = f(reporter, path.toString)

      /** Write to the file at the path, which resolves against the workspace root, with the reporter. */
      inline def f(reporter: FileReporter, path: os.SubPath): Arguments = f(reporter, path.toString)

      /**
       * Write with the reporter to its default file in the `ConsolidatedTest` module's folder in Mill's output folder:
       * `consolidated.json` for the JSON reporter, and `consolidated.txt` for the others.
       */
      def f(reporter: FileReporterWithDefaultFile): Arguments = new Arguments(consolidationArguments, defaultPathFileReporters :+ reporter, testArguments)

      /** Write to the file at the path with the reporter. A relative path resolves against the workspace root. */
      def fileReporter(path: String, reporter: FileReporter): Arguments = f(reporter, path)

      /** Write to the file at the path with the reporter. */
      inline def fileReporter(path: os.Path, reporter: FileReporter): Arguments = f(reporter, path.toString)

      /** Write to the file at the path, which resolves against the workspace root, with the reporter. */
      inline def fileReporter(path: os.SubPath, reporter: FileReporter): Arguments = f(reporter, path.toString)

      /**
       * Write with the reporter to its default file in the `ConsolidatedTest` module's folder in Mill's output folder:
       * `consolidated.json` for the JSON reporter, and `consolidated.txt` for the others.
       */
      def fileReporter(reporter: FileReporterWithDefaultFile): Arguments = f(reporter)

      /**
       * Set `--halt-on-failure`, which stops new tests from starting after a failure, such as a failed test or compile.
       *
       * After a failure, `scalatest/test` does not start:
       *
       *  - the tests of any other module;
       *  - any more test workers. A test worker is a JVM process in which Mill runs test classes;
       *  - any test class that is waiting for a test worker.
       *
       * If a test class fails, its test worker also does not start any more tests or test classes. `scalatest/test` waits
       * for everything that is already running to finish.
       */
      def haltOnFailure: Arguments = withConsolidationArguments(_.withHaltOnFailure)

      /** Add a `-D` for each key and value. A later value for a key replaces the earlier one. */
      def D(first: (String, String), rest: (String, String)*): Arguments =
        withTestArguments { current =>
          val configMap = current.configMapEntryArgument.fold(Map.empty[String, String])(_.values)
          current.copy(configMapEntryArgument = Some(ConfigMapEntryArgument(configMap ++ (first +: rest))))
        }

      /** Add a `-D` for each key and value. A later value for a key replaces the earlier one. */
      def config(first: (String, String), rest: (String, String)*): Arguments = D(first, rest*)

      /** Add an `-n`, which runs only the tests tagged with the tag. */
      def n(tag: String): Arguments =
        withTestArguments { current =>
          val tags = current.tagsToIncludeArgument.fold(Set.empty[String])(_.tags)
          current.copy(tagsToIncludeArgument = Some(TagsToIncludeArgument(tags + tag)))
        }

      /** Add an `-n`, which runs only the tests tagged with the tag. */
      def includeTags(tag: String): Arguments = n(tag)

      /** Add an `-l`, which leaves out the tests tagged with the tag. */
      def l(tag: String): Arguments =
        withTestArguments { current =>
          val tags = current.tagsToExcludeArgument.fold(Set.empty[String])(_.tags)
          current.copy(tagsToExcludeArgument = Some(TagsToExcludeArgument(tags + tag)))
        }

      /** Add an `-l`, which leaves out the tests tagged with the tag. */
      def excludeTags(tag: String): Arguments = l(tag)

      /** Set the `-P` thread count, replacing any earlier one. */
      def P(threadCount: Int): Arguments =
        withTestArguments(
          _.copy(parallelRunArgument = Some(ParallelRunArgument(sortsSuites = false, ParallelRunArgument.ThreadCount.Fixed(threadCount))))
        )

      /** Set the `-P` thread count, replacing any earlier one. */
      def parallel(threadCount: Int): Arguments = P(threadCount)

      /** Add an `-m`, which runs the suites in the package but not in its sub-packages. */
      def m(packageName: String): Arguments =
        withTestArguments { current =>
          val packageNames = current.membersOnlyArgument.fold(Seq.empty[String])(_.packageNames)
          current.copy(membersOnlyArgument = Some(MembersOnlyArgument(packageNames :+ packageName)))
        }

      /** Add an `-m`, which runs the suites in the package but not in its sub-packages. */
      def membersOnly(packageName: String): Arguments = m(packageName)

      /** Add a `-w`, which runs the suites in the package and its sub-packages. */
      def w(packageName: String): Arguments =
        withTestArguments { current =>
          val packageNames = current.wildcardArgument.fold(Seq.empty[String])(_.packageNames)
          current.copy(wildcardArgument = Some(WildcardArgument(packageNames :+ packageName)))
        }

      /** Add a `-w`, which runs the suites in the package and its sub-packages. */
      def wildcard(packageName: String): Arguments = w(packageName)

      /** Add a `-s`, which runs the suite with the fully qualified class name. */
      def s(className: String): Arguments = withSelection(_.withSuite(Suite(className, Seq.empty, Seq.empty)))

      /** Add a `-s`, which runs the suite with the fully qualified class name. */
      def suite(className: String): Arguments = s(className)

      /** Add a `-t`, which runs the test of that name: in the suite of the latest `-s`, or in every suite where none precedes it. */
      def t(testName: String): Arguments = withSelection(_.withTest(TestSelector.Name(testName)))

      /** Add a `-t`, which runs the test of that name: in the suite of the latest `-s`, or in every suite where none precedes it. */
      def testName(testName: String): Arguments = t(testName)

      /**
       * Add a `-z`, which runs the tests whose names contain the text: in the suite of the latest `-s`, or in every
       * suite where none precedes it.
       */
      def z(substring: String): Arguments = withSelection(_.withTest(TestSelector.NameSubstring(substring)))

      /**
       * Add a `-z`, which runs the tests whose names contain the text: in the suite of the latest `-s`, or in every
       * suite where none precedes it.
       */
      def testNameSubstring(substring: String): Arguments = z(substring)

      /** Set the `-F` span scale factor, replacing any earlier one. */
      def F(factor: Double): Arguments = withTestArguments(_.copy(spanScaleFactorArgument = Some(SpanScaleFactorArgument(factor))))

      /** Set the `-F` span scale factor, replacing any earlier one. */
      def spanScaleFactor(factor: Double): Arguments = F(factor)

      /** Set the `-T` test sorting timeout, in seconds, replacing any earlier one. */
      def T(timeout: Double): Arguments =
        withTestArguments(_.copy(testSortingReporterTimeoutArgument = Some(TestSortingReporterTimeoutArgument(timeout))))

      /** Set the `-T` test sorting timeout, in seconds, replacing any earlier one. */
      def testSortingTimeout(timeout: Double): Arguments = T(timeout)

      /** Set the `-S` seed, replacing any earlier one. */
      def S(seed: Long): Arguments = withTestArguments(_.copy(seedArgument = Some(SeedArgument(seed))))

      /** Set the `-S` seed, replacing any earlier one. */
      def seed(seed: Long): Arguments = S(seed)

      /** Set the `-W` slowpoke delay and period, in seconds, replacing any earlier ones. */
      def W(delay: Int, period: Int): Arguments = withTestArguments(_.copy(slowpokeArgument = Some(SlowpokeArgument(delay, period))))

      /** Set the `-W` slowpoke delay and period, in seconds, replacing any earlier ones. */
      def slowpokeDetection(delay: Int, period: Int): Arguments = W(delay, period)

      /**
       * Resolve file outputs with no path to the default file name in the given module output directory.
       */
      private[mill] def argumentsResolvedWith(moduleOutputDirectory: os.Path): (ConsolidationArguments, ScalaTestArguments.Parsed) = {
        val withDefaultPathFileOutputs = defaultPathFileReporters.foldLeft(consolidationArguments) { (arguments, reporter) =>
          arguments.withFileOutput(reporter.argument, moduleOutputDirectory / reporter.defaultFileName)
        }
        withDefaultPathFileOutputs -> testArguments
      }

      private def withConsolidationArguments(change: ConsolidationArguments => ConsolidationArguments): Arguments =
        new Arguments(change(consolidationArguments), defaultPathFileReporters, testArguments)

      private def withTestArguments(change: ScalaTestArguments.Parsed => ScalaTestArguments.Parsed): Arguments =
        new Arguments(consolidationArguments, defaultPathFileReporters, change(testArguments))

      private def withSelection(change: SuiteAndTestSelectionArgument => SuiteAndTestSelectionArgument): Arguments =
        withTestArguments { current =>
          val selection = current.suiteAndTestSelectionArgument.getOrElse(SuiteAndTestSelectionArgument.empty)
          current.copy(suiteAndTestSelectionArgument = Some(change(selection)))
        }
    }

    /**
     * A reporter, with its formatting and filtering options, for `.o` or `.f` to write the consolidated output with. A
     * build starts one from `H`, `P` or `J` and adds options to it, as in `H.w.c`.
     */
    sealed trait Reporter {

      private[mill] def argument: ConsolidationReporterArgument

      /** The reporter as `scalatest/test` reads it after `-o` or `-f`, such as `Hwc`. */
      override def toString: String = argument.args
    }

    /** A reporter that `.o` can write to the console with. */
    sealed trait ConsoleReporter extends Reporter

    /** A reporter that `.f` can write to a file with. */
    sealed trait FileReporter extends Reporter

    /**
     * A file reporter that `.f` can take without a path. It writes to `defaultFileName` in the module's folder in Mill's
     * output folder.
     */
    sealed trait FileReporterWithDefaultFile extends FileReporter {

      /** The name of the file this reporter writes to when `.f` is given no path. */
      private[mill] def defaultFileName: String
    }

    /** A reporter that can take formatting options. */
    sealed trait FormattingOptions[R] {
      protected def withFormatting(formatting: OutputFormatting): R
    }

    /** A reporter that can turn off colour. JSON output has no colour, so the JSON reporter cannot. */
    sealed trait NoColourOption[R] extends FormattingOptions[R] {

      /** Write without colour. */
      def w: R = withFormatting(OutputFormatting.WithoutColour)
    }

    /** A reporter that can show each test's duration. Only the reporters that write human-readable output can. */
    sealed trait DurationsOption[R] extends FormattingOptions[R] {

      /** Show each test's duration. */
      def d: R = withFormatting(OutputFormatting.Durations)
    }

    /** A reporter that can write terse progress. Only the reporters that write progress output can. */
    sealed trait TerseOption[R] {

      /** Write terse progress, which is one character for each result, in place of counts lines. Only `.f` takes the reporter that this returns. */
      def t: R
    }

    /** A reporter that can leave things out of its output. Every reporter that writes human-readable or JSON output can. */
    sealed trait FilterOptions[R] {

      /** Leave out tests that succeeded. */
      def c: R = withFilter(OutputFilter.SucceededTests)

      /** Leave out ignored tests. */
      def x: R = withFilter(OutputFilter.IgnoredTests)

      /** Leave out pending tests. */
      def e: R = withFilter(OutputFilter.PendingTests)

      /** Leave out info messages. */
      def o: R = withFilter(OutputFilter.InfoMessages)

      /** Leave out markup messages. */
      def m: R = withFilter(OutputFilter.MarkupMessages)

      /** Leave out pending scopes. */
      def r: R = withFilter(OutputFilter.PendingScopes)

      protected def withFilter(filter: OutputFilter): R
    }

    /** The reporter that writes human-readable output, with the options given so far. */
    final class HumanReadable private[Consolidation] (private[mill] val argument: ConsolidationReporterArgument.HumanReadable)
        extends ConsoleReporter,
          FileReporterWithDefaultFile,
          NoColourOption[HumanReadable],
          DurationsOption[HumanReadable],
          FilterOptions[HumanReadable] {

      /** Also write progress output, keeping the options given so far. */
      def P: HumanReadableAndProgress =
        new HumanReadableAndProgress(ConsolidationReporterArgument.ProgressAndHumanReadable(argument.outputFormatting, argument.outputFilters))

      private[mill] def defaultFileName: String = Consolidation.textFileName

      protected def withFormatting(formatting: OutputFormatting): HumanReadable =
        new HumanReadable(argument.copy(outputFormatting = argument.outputFormatting + formatting))

      protected def withFilter(filter: OutputFilter): HumanReadable =
        new HumanReadable(argument.copy(outputFilters = argument.outputFilters + filter))
    }

    /** The reporter that writes progress output, with the options given so far. It has no default file. */
    final class Progress private[Consolidation] (private[mill] val argument: ConsolidationReporterArgument.Progress)
        extends ConsoleReporter,
          FileReporter,
          NoColourOption[Progress],
          TerseOption[TerseProgress] {

      /** Also write human-readable output, keeping the options given so far. */
      def H: HumanReadableAndProgress =
        new HumanReadableAndProgress(ConsolidationReporterArgument.ProgressAndHumanReadable(argument.outputFormatting, Set.empty))

      def t: TerseProgress = new TerseProgress(argument.copy(outputFormatting = argument.outputFormatting + OutputFormatting.Terse))

      protected def withFormatting(formatting: OutputFormatting): Progress =
        new Progress(argument.copy(outputFormatting = argument.outputFormatting + formatting))
    }

    /** The reporter that writes terse progress, with the options given so far. It writes only to a file, and has no default file. */
    final class TerseProgress private[Consolidation] (private[mill] val argument: ConsolidationReporterArgument.Progress)
        extends FileReporter,
          NoColourOption[TerseProgress],
          TerseOption[TerseProgress] {

      /** Also write human-readable output, keeping the options given so far. */
      def H: HumanReadableAndTerseProgress =
        new HumanReadableAndTerseProgress(ConsolidationReporterArgument.ProgressAndHumanReadable(argument.outputFormatting, Set.empty))

      def t: TerseProgress = this

      protected def withFormatting(formatting: OutputFormatting): TerseProgress =
        new TerseProgress(argument.copy(outputFormatting = argument.outputFormatting + formatting))
    }

    /** The reporter that writes JSON output, with the options given so far. It writes only to a file. */
    final class Json private[Consolidation] (private[mill] val argument: ConsolidationReporterArgument.Json)
        extends FileReporterWithDefaultFile,
          FilterOptions[Json] {

      private[mill] def defaultFileName: String = "consolidated.json"

      protected def withFilter(filter: OutputFilter): Json =
        new Json(argument.copy(outputFilters = argument.outputFilters + filter))
    }

    /** The reporter that writes both human-readable and progress output, with the options given so far. */
    final class HumanReadableAndProgress private[Consolidation] (
        private[mill] val argument: ConsolidationReporterArgument.ProgressAndHumanReadable
    ) extends ConsoleReporter,
          FileReporterWithDefaultFile,
          NoColourOption[HumanReadableAndProgress],
          DurationsOption[HumanReadableAndProgress],
          TerseOption[HumanReadableAndTerseProgress],
          FilterOptions[HumanReadableAndProgress] {

      def t: HumanReadableAndTerseProgress =
        new HumanReadableAndTerseProgress(argument.copy(outputFormatting = argument.outputFormatting + OutputFormatting.Terse))

      private[mill] def defaultFileName: String = Consolidation.textFileName

      protected def withFormatting(formatting: OutputFormatting): HumanReadableAndProgress =
        new HumanReadableAndProgress(argument.copy(outputFormatting = argument.outputFormatting + formatting))

      protected def withFilter(filter: OutputFilter): HumanReadableAndProgress =
        new HumanReadableAndProgress(argument.copy(outputFilters = argument.outputFilters + filter))
    }

    /**
     * The reporter that writes both human-readable output and terse progress, with the options given so far. It writes only
     * to a file.
     */
    final class HumanReadableAndTerseProgress private[Consolidation] (
        private[mill] val argument: ConsolidationReporterArgument.ProgressAndHumanReadable
    ) extends FileReporterWithDefaultFile,
          NoColourOption[HumanReadableAndTerseProgress],
          DurationsOption[HumanReadableAndTerseProgress],
          TerseOption[HumanReadableAndTerseProgress],
          FilterOptions[HumanReadableAndTerseProgress] {

      def t: HumanReadableAndTerseProgress = this

      private[mill] def defaultFileName: String = Consolidation.textFileName

      protected def withFormatting(formatting: OutputFormatting): HumanReadableAndTerseProgress =
        new HumanReadableAndTerseProgress(argument.copy(outputFormatting = argument.outputFormatting + formatting))

      protected def withFilter(filter: OutputFilter): HumanReadableAndTerseProgress =
        new HumanReadableAndTerseProgress(argument.copy(outputFilters = argument.outputFilters + filter))
    }

    private val textFileName: String = "consolidated.txt"

    private def moduleSelectorsFrom(first: String, rest: Seq[String]): Vector[ModuleSelectorArgument] =
      (first +: rest).map(ModuleSelectorArgument(_)).toVector
  }
}
