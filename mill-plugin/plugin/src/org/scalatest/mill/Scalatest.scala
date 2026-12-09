package org.scalatest.mill

import java.nio.file.Path
import scala.collection.immutable.VectorMap

// Only inline members name a Mill or os-lib type, because the plugin's unit tests load these objects and classes
// without those types on their classpath.
//
// Inline bodies call only public members. Each inline call is compiled into the build's own code, so a private member
// called from one would need a public accessor whose signature could then never change.

/** The plugin's values for a build's own code. */
object Scalatest {

  /** Where a `ConsolidatedTest` module's chain of calls starts: `select`, and the output letters `H`, `P` and `J`. */
  object Consolidation {

    /** Human-readable output. */
    val H: HumanReadable = new HumanReadable("")

    /** Progress output. */
    val P: Progress = new Progress("")

    /** JSON output. */
    val J: Json = new Json("")

    /** Starts an argument value holding the module selectors, such as `__.it`. */
    def select(first: String, rest: String*): Arguments =
      new Arguments(Settings(moduleSelectors = moduleSelectorsFrom(first, rest)))

    /** Starts an argument value selecting the test modules, such as `core.it`. */
    inline def select(first: mill.javalib.TestModule, rest: mill.javalib.TestModule*): Arguments =
      select(first.moduleSegments.render, rest.map(_.moduleSegments.render)*)

    /** A `ConsolidatedTest` module's arguments. Each call returns a new argument value and leaves this one unchanged. */
    final class Arguments private[Consolidation] (settings: Settings) {

      /** Adds the module selectors, such as `__.it`. */
      def select(first: String, rest: String*): Arguments =
        changed(current => current.copy(moduleSelectors = current.moduleSelectors ++ Consolidation.moduleSelectorsFrom(first, rest)))

      /** Adds the test modules, such as `core.it`. */
      inline def select(first: mill.javalib.TestModule, rest: mill.javalib.TestModule*): Arguments =
        select(first.moduleSegments.render, rest.map(_.moduleSegments.render)*)

      /** Sets an `-o` with no output letter, replacing any earlier `-o`. */
      def o(): Arguments = withStdout(StdoutReporter.WithoutLetters)

      /** Sets the `-o`, replacing any earlier `-o`. */
      def o(letters: StdoutLetters): Arguments = withStdout(StdoutReporter.WithLetters(letters))

      /** Sets an `-o` with no output letter, replacing any earlier `-o`. */
      def stdoutReporter(): Arguments = o()

      /** Sets the `-o`, replacing any earlier `-o`. */
      def stdoutReporter(letters: StdoutLetters): Arguments = o(letters)

      /** Adds an `-f` naming the file at the path. A relative path resolves against the workspace root. */
      def f(letters: FileLetters, path: String): Arguments = withFile(FileReporter.AtPath(letters, path))

      /** Adds an `-f` naming the file at the path. */
      inline def f(letters: FileLetters, path: os.Path): Arguments = f(letters, path.toString)

      /** Adds an `-f` naming the file at the path, which resolves against the workspace root. */
      inline def f(letters: FileLetters, path: os.SubPath): Arguments = f(letters, path.toString)

      /**
       * Adds an `-f` naming the file `consolidated.json` for `J`, or `consolidated.txt` otherwise, in the
       * `ConsolidatedTest` module's own folder in Mill's output folder.
       */
      def f(letters: FileLettersWithoutPath): Arguments = withFile(FileReporter.InConsolidatedTestFolder(letters))

      /** Adds an `-f` naming the file at the path. A relative path resolves against the workspace root. */
      def fileReporter(path: String, letters: FileLetters): Arguments = f(letters, path)

      /** Adds an `-f` naming the file at the path. */
      inline def fileReporter(path: os.Path, letters: FileLetters): Arguments = f(letters, path.toString)

      /** Adds an `-f` naming the file at the path, which resolves against the workspace root. */
      inline def fileReporter(path: os.SubPath, letters: FileLetters): Arguments = f(letters, path.toString)

      /**
       * Adds an `-f` naming the file `consolidated.json` for `J`, or `consolidated.txt` otherwise, in the
       * `ConsolidatedTest` module's own folder in Mill's output folder.
       */
      def fileReporter(letters: FileLettersWithoutPath): Arguments = f(letters)

      /** Adds the class globs, such as `samples.Ledger*`. */
      def classes(first: String, rest: String*): Arguments =
        changed(current => current.copy(classGlobs = current.classGlobs ++ (first +: rest).map(ClassGlob(_))))

      /** Adds a `-D` for each key and value. A later value for a key replaces the earlier one. */
      def D(first: (String, String), rest: (String, String)*): Arguments =
        changed(current => current.copy(configMapEntries = current.configMapEntries ++ (first +: rest)))

      /** Adds a `-D` for each key and value. A later value for a key replaces the earlier one. */
      def config(first: (String, String), rest: (String, String)*): Arguments = D(first, rest*)

      /** Adds an `-n`, which runs only the tests tagged with the tag. */
      def n(tag: String): Arguments = withTestSelection(AllowedFlag.IncludedTags, tag)

      /** Adds an `-n`, which runs only the tests tagged with the tag. */
      def includeTags(tag: String): Arguments = n(tag)

      /** Adds an `-l`, which leaves out the tests tagged with the tag. */
      def l(tag: String): Arguments = withTestSelection(AllowedFlag.ExcludedTags, tag)

      /** Adds an `-l`, which leaves out the tests tagged with the tag. */
      def excludeTags(tag: String): Arguments = l(tag)

      /** Sets the `-P` thread count, replacing any earlier one. */
      def P(threadCount: Int): Arguments = changed(_.copy(threadCount = Some(threadCount)))

      /** Sets the `-P` thread count, replacing any earlier one. */
      def parallel(threadCount: Int): Arguments = P(threadCount)

      /** Adds an `-m`, which runs the suites in the package but not in its sub-packages. */
      def m(packageName: String): Arguments = withTestSelection(AllowedFlag.MembersOnly, packageName)

      /** Adds an `-m`, which runs the suites in the package but not in its sub-packages. */
      def membersOnly(packageName: String): Arguments = m(packageName)

      /** Adds a `-w`, which runs the suites in the package and its sub-packages. */
      def w(packageName: String): Arguments = withTestSelection(AllowedFlag.Wildcard, packageName)

      /** Adds a `-w`, which runs the suites in the package and its sub-packages. */
      def wildcard(packageName: String): Arguments = w(packageName)

      /** Adds a `-t`, which runs the test of that name. */
      def t(testName: String): Arguments = withTestSelection(AllowedFlag.TestName, testName)

      /** Adds a `-t`, which runs the test of that name. */
      def testName(testName: String): Arguments = t(testName)

      /** Adds a `-z`, which runs the tests whose names contain the text. */
      def z(substring: String): Arguments = withTestSelection(AllowedFlag.TestNameSubstring, substring)

      /** Adds a `-z`, which runs the tests whose names contain the text. */
      def testNameSubstring(substring: String): Arguments = z(substring)

      /** Sets the `-F` span scale factor, replacing any earlier one. */
      def F(factor: Double): Arguments = changed(_.copy(spanScaleFactor = Some(factor)))

      /** Sets the `-F` span scale factor, replacing any earlier one. */
      def spanScaleFactor(factor: Double): Arguments = F(factor)

      /** Sets the `-T` test sorting timeout, in seconds, replacing any earlier one. */
      def T(timeout: Double): Arguments = changed(_.copy(testSortingTimeout = Some(timeout)))

      /** Sets the `-T` test sorting timeout, in seconds, replacing any earlier one. */
      def testSortingTimeout(timeout: Double): Arguments = T(timeout)

      /** Sets the `-S` seed, replacing any earlier one. */
      def S(seed: Long): Arguments = changed(_.copy(seed = Some(seed)))

      /** Sets the `-S` seed, replacing any earlier one. */
      def seed(seed: Long): Arguments = S(seed)

      /** Sets the `-W` slowpoke delay and period, in seconds, replacing any earlier ones. */
      def W(delay: Int, period: Int): Arguments = changed(_.copy(slowpokeDetection = Some(SlowpokeDetection(delay, period))))

      /** Sets the `-W` slowpoke delay and period, in seconds, replacing any earlier ones. */
      def slowpokeDetection(delay: Int, period: Int): Arguments = W(delay, period)

      /** The arguments of `scalatest/test`, where `consolidatedTestFolder` is the `ConsolidatedTest` module's own folder in Mill's output folder. */
      private[mill] def forTestCommand(consolidatedTestFolder: Path): Seq[String] =
        settings.moduleSelectors.map(_.text) ++
          settings.stdout.map(_.argument) ++
          settings.outputFiles.flatMap(_.arguments(consolidatedTestFolder)) ++
          separated

      private lazy val frameworkArguments: Seq[String] =
        settings.configMapEntries.map((key, value) => s"${AllowedFlag.ConfigMapEntry.text}$key=$value").toSeq ++
          settings.threadCount.map(count => s"${AllowedFlag.Parallel.text}$count") ++
          settings.testSelections.flatMap(_.arguments) ++
          flagged(AllowedFlag.SpanScaleFactor, settings.spanScaleFactor) ++
          flagged(AllowedFlag.TestSortingTimeout, settings.testSortingTimeout) ++
          flagged(AllowedFlag.Seed, settings.seed) ++
          settings.slowpokeDetection.toSeq.flatMap(_.arguments)

      private def flagged[A](flag: AllowedFlag, number: Option[A]): Seq[String] = number.toSeq.flatMap(value => Seq(flag.text, value.toString))

      private def separated: Seq[String] = {
        val separator = TestCommandArguments.separator
        val classGlobs = settings.classGlobs.map(_.text)
        if (frameworkArguments.nonEmpty)
          (separator +: classGlobs) ++ (separator +: frameworkArguments)
        else if (classGlobs.nonEmpty)
          separator +: classGlobs
        else
          Nil
      }

      private def withStdout(stdout: StdoutReporter): Arguments = changed(_.copy(stdout = Some(stdout)))

      private def withFile(file: FileReporter): Arguments = changed(current => current.copy(outputFiles = current.outputFiles :+ file))

      private def withTestSelection(flag: AllowedFlag, value: String): Arguments =
        changed(current => current.copy(testSelections = current.testSelections :+ TestSelection(flag, value)))

      private def changed(change: Settings => Settings): Arguments = new Arguments(change(settings))
    }

    /** The output letters, and formatting and filtering characters, of an output argument. */
    sealed trait OutputLetters {

      /** The letters and characters, as `scalatest/test` reads them after `-o` or `-f`. */
      private[mill] def text: String
    }

    /** The output letters that `.o` takes. */
    sealed trait StdoutLetters extends OutputLetters

    /** The output letters that `.f` takes with a path. */
    sealed trait FileLetters extends OutputLetters

    /** The output letters that `.f` takes without a path. */
    sealed trait FileLettersWithoutPath extends FileLetters {

      /** The name of the file in the `ConsolidatedTest` module's own folder. */
      private[mill] def fileName: String
    }

    /** Output letters that a formatting or filtering character may follow. */
    sealed trait FollowedByCharacters[Letters] {
      protected def withCharacter(character: Char): Letters
    }

    /** Output letters that `w` may follow: all but `J`. */
    sealed trait WithoutColourCharacter[Letters] extends FollowedByCharacters[Letters] {

      /** Without colour. */
      def w: Letters = withCharacter('w')
    }

    /** Output letters that `d` may follow: those holding `H`. */
    sealed trait DurationsCharacter[Letters] extends FollowedByCharacters[Letters] {

      /** With durations. */
      def d: Letters = withCharacter('d')
    }

    /** Output letters that a filtering character may follow: all but `P` alone. */
    sealed trait FilteringCharacters[Letters] extends FollowedByCharacters[Letters] {

      /** Omits succeeded tests. */
      def c: Letters = withCharacter('c')

      /** Omits ignored tests. */
      def x: Letters = withCharacter('x')

      /** Omits pending tests. */
      def e: Letters = withCharacter('e')

      /** Omits info messages. */
      def o: Letters = withCharacter('o')

      /** Omits markup messages. */
      def m: Letters = withCharacter('m')

      /** Omits pending scopes. */
      def r: Letters = withCharacter('r')
    }

    /** `H`, and the characters that follow it. */
    final class HumanReadable private[Consolidation] (characters: String)
        extends StdoutLetters,
          FileLettersWithoutPath,
          WithoutColourCharacter[HumanReadable],
          DurationsCharacter[HumanReadable],
          FilteringCharacters[HumanReadable] {

      /** `H` with `P`, keeping the characters already given. */
      def P: HumanReadableAndProgress = new HumanReadableAndProgress(characters)

      private[mill] def text: String = s"H$characters"

      private[mill] def fileName: String = Consolidation.textFileName

      protected def withCharacter(character: Char): HumanReadable = new HumanReadable(Consolidation.adding(character, characters))
    }

    /** `P`, and the characters that follow it. */
    final class Progress private[Consolidation] (characters: String) extends StdoutLetters, FileLetters, WithoutColourCharacter[Progress] {

      /** `H` with `P`, keeping the characters already given. */
      def H: HumanReadableAndProgress = new HumanReadableAndProgress(characters)

      private[mill] def text: String = s"P$characters"

      protected def withCharacter(character: Char): Progress = new Progress(Consolidation.adding(character, characters))
    }

    /** `J`, and the characters that follow it. */
    final class Json private[Consolidation] (characters: String) extends FileLettersWithoutPath, FilteringCharacters[Json] {

      private[mill] def text: String = s"J$characters"

      private[mill] def fileName: String = "consolidated.json"

      protected def withCharacter(character: Char): Json = new Json(Consolidation.adding(character, characters))
    }

    /** `H` with `P`, and the characters that follow them. */
    final class HumanReadableAndProgress private[Consolidation] (characters: String)
        extends StdoutLetters,
          FileLettersWithoutPath,
          WithoutColourCharacter[HumanReadableAndProgress],
          DurationsCharacter[HumanReadableAndProgress],
          FilteringCharacters[HumanReadableAndProgress] {

      private[mill] def text: String = s"HP$characters"

      private[mill] def fileName: String = Consolidation.textFileName

      protected def withCharacter(character: Char): HumanReadableAndProgress =
        new HumanReadableAndProgress(Consolidation.adding(character, characters))
    }

    private val textFileName: String = "consolidated.txt"

    private def moduleSelectorsFrom(first: String, rest: Seq[String]): Vector[ModuleSelectorArgument] =
      (first +: rest).map(ModuleSelectorArgument(_)).toVector

    private def adding(character: Char, characters: String): String =
      if (characters.contains(character)) characters else characters :+ character

    private[Consolidation] enum StdoutReporter {
      case WithoutLetters
      case WithLetters(letters: StdoutLetters)

      def argument: String =
        this match {
          case WithoutLetters => OutputArgumentKind.Stdout.flag
          case WithLetters(letters) => OutputArgumentKind.Stdout.flag + letters.text
        }
    }

    private[Consolidation] enum FileReporter {
      case AtPath(letters: FileLetters, path: String)
      case InConsolidatedTestFolder(letters: FileLettersWithoutPath)

      def arguments(consolidatedTestFolder: Path): Seq[String] =
        this match {
          case AtPath(letters, path) => Seq(OutputArgumentKind.File.flag + letters.text, path)
          case InConsolidatedTestFolder(letters) =>
            Seq(OutputArgumentKind.File.flag + letters.text, consolidatedTestFolder.resolve(letters.fileName).toAbsolutePath.toString)
        }
    }

    /** An `-n`, `-l`, `-m`, `-w`, `-t` or `-z`, with its value. */
    private[Consolidation] final case class TestSelection(flag: AllowedFlag, value: String) {

      def arguments: Seq[String] = Seq(flag.text, value)
    }

    private[Consolidation] final case class SlowpokeDetection(delay: Int, period: Int) {

      def arguments: Seq[String] = Seq(AllowedFlag.SlowpokeDetection.text, delay.toString, period.toString)
    }

    /**
     * @param configMapEntries one entry for each key, holding its latest value, in the order each key was first given
     * @param testSelections in call order
     */
    private[Consolidation] final case class Settings(
        moduleSelectors: Vector[ModuleSelectorArgument],
        stdout: Option[StdoutReporter] = None,
        outputFiles: Vector[FileReporter] = Vector.empty,
        classGlobs: Vector[ClassGlob] = Vector.empty,
        configMapEntries: VectorMap[String, String] = VectorMap.empty,
        threadCount: Option[Int] = None,
        testSelections: Vector[TestSelection] = Vector.empty,
        spanScaleFactor: Option[Double] = None,
        testSortingTimeout: Option[Double] = None,
        seed: Option[Long] = None,
        slowpokeDetection: Option[SlowpokeDetection] = None
    )
  }
}
