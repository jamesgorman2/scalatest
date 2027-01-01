package org.scalatest.mill.arguments

import org.scalatest.arguments.Arguments
import org.scalatest.consolidation.OutputFilter
import org.scalatest.consolidation.OutputFormatting
import org.scalatest.matchers.should
import org.scalatest.mill.ParsedScalaTestArguments
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.arguments.ConsolidationReporterArgument.HumanReadable
import org.scalatest.mill.arguments.ConsolidationReporterArgument.Json
import org.scalatest.mill.arguments.ConsolidationReporterArgument.Noop
import org.scalatest.mill.arguments.ConsolidationReporterArgument.Progress
import org.scalatest.mill.arguments.ConsolidationReporterArgument.ProgressAndHumanReadable
import org.scalatest.wordspec.AnyWordSpec

final class PluginArgumentParserSpec extends AnyWordSpec with should.Matchers {

  private val humanReadable: HumanReadable = HumanReadable(Set.empty, Set.empty)

  private val json: Json = Json(Set.empty)

  private val withoutColour: Set[OutputFormatting] = Set(OutputFormatting.WithoutColour)

  private val withoutColourWithDurations: Set[OutputFormatting] = Set(OutputFormatting.WithoutColour, OutputFormatting.Durations)

  private val coreTest: Seq[ModuleSelectorArgument] = Seq(ModuleSelectorArgument("core.test"))

  private val testArgumentFlags: Seq[String] = Seq("-D", "-n", "-l", "-P", "-m", "-w", "-s", "-F", "-T", "-t", "-z", "-S", "-W")

  private def parsed(arguments: String*): (ConsolidationArguments, Arguments.Parsed) =
    PluginArgumentParser.default.parse(arguments).fold(rejection => fail(s"${arguments.mkString(" ")} was rejected: ${rejection.message}"), identity)

  private def consolidationArguments(arguments: String*): ConsolidationArguments = {
    val (consolidationArguments, _) = parsed(arguments*)
    consolidationArguments
  }

  private def testArguments(arguments: String*): Arguments.Parsed = {
    val (_, testArguments) = parsed(("core.test" +: "--" +: arguments)*)
    testArguments
  }

  private def expected(
      consoleReporter: Option[ConsolidationReporterArgument] = None,
      fileReporters: Seq[(ConsolidationReporterArgument, os.FilePath)] = Nil,
      moduleSelectors: Seq[ModuleSelectorArgument] = coreTest
  ): ConsolidationArguments =
    ConsolidationArguments(
      consoleReporter.map(ConsoleOutputArgument(_)),
      Option.when(fileReporters.nonEmpty)(FileOutputArgument(fileReporters)),
      moduleSelectors
    )

  private def consoleReporter(argument: String): ConsolidationReporterArgument =
    consolidationArguments("core.test", argument).consoleOutputArgument.fold(fail(s"$argument did not set a console reporter"))(_.reporter)

  private def fileReporters(arguments: String*): Seq[(ConsolidationReporterArgument, os.FilePath)] =
    consolidationArguments(("core.test" +: arguments)*).fileOutputArgument.toSeq.flatMap(_.reporters)

  private def fileReporter(argument: String): ConsolidationReporterArgument = {
    val (reporter, _) = fileReporters(argument, "tests.txt").head
    reporter
  }

  private def rejection(arguments: String*): ScalatestCommandException =
    PluginArgumentParser.default.parse(arguments).left.getOrElse(fail(s"${arguments.mkString(" ")} was accepted"))

  private def testArgumentRejection(arguments: String*): ScalatestCommandException = rejection(("core.test" +: "--" +: arguments)*)

  private def flagOfInvalidTestArgument(arguments: String*): String =
    testArgumentRejection(arguments*) match {
      case ScalatestCommandException.InvalidTestArgument(flag, _, _) => flag
      case other => fail(s"${arguments.mkString(" ")} was rejected as another failure: ${other.message}")
    }

  "scalatest/test's arguments" when {
    "given no output argument" should {
      "hold no console output argument and no file output argument" in {
        consolidationArguments("core.test") shouldBe expected()
      }
    }

    "given -oH" should {
      "write human-readable output to the console, wherever it is given" in {
        consolidationArguments("core.test", "-oH") shouldBe expected(Some(humanReadable))
        consolidationArguments("-oH", "core.test") shouldBe expected(Some(humanReadable))
      }
    }

    "given formatting and filtering characters on an output argument" should {
      "read w as no colour and d as durations" in {
        consoleReporter("-oHw") shouldBe HumanReadable(Set(OutputFormatting.WithoutColour), Set.empty)
        consoleReporter("-oHd") shouldBe HumanReadable(Set(OutputFormatting.Durations), Set.empty)
      }

      "read each filtering character as its output filter" in {
        val filterByCharacter = Seq(
          "c" -> OutputFilter.SucceededTests,
          "x" -> OutputFilter.IgnoredTests,
          "e" -> OutputFilter.PendingTests,
          "o" -> OutputFilter.InfoMessages,
          "m" -> OutputFilter.MarkupMessages,
          "r" -> OutputFilter.PendingScopes
        )
        for ((character, filter) <- filterByCharacter) {
          consoleReporter(s"-oH$character") shouldBe HumanReadable(Set.empty, Set(filter))
        }
      }

      "hold them all on one argument" in {
        consoleReporter("-oHwdcxeomr") shouldBe HumanReadable(withoutColourWithDurations, OutputFilter.values.toSet)
      }

      "hold them on an -fH" in {
        fileReporter("-fHwc") shouldBe HumanReadable(Set(OutputFormatting.WithoutColour), Set(OutputFilter.SucceededTests))
      }

      "hold each character once, whatever the order and repeats of the characters" in {
        for (argument <- Seq("-fHcw", "-fHwwcc")) {
          fileReporter(argument) shouldBe HumanReadable(Set(OutputFormatting.WithoutColour), Set(OutputFilter.SucceededTests))
        }
      }

      "hold the filtering characters on an -fJ" in {
        fileReporter("-fJcxeomr") shouldBe Json(OutputFilter.values.toSet)
      }
    }

    "given P on an output argument" should {
      "hold no formatting where no character follows it" in {
        consoleReporter("-oP") shouldBe Progress(Set.empty)
        fileReporter("-fP") shouldBe Progress(Set.empty)
      }

      "hold w on an -oP" in {
        consoleReporter("-oPw") shouldBe Progress(withoutColour)
      }

      "read t as terse progress on an -fP, alone or beside w" in {
        fileReporter("-fPt") shouldBe Progress(Set(OutputFormatting.Terse))
        fileReporter("-fPwt") shouldBe Progress(Set(OutputFormatting.WithoutColour, OutputFormatting.Terse))
      }
    }

    "given H and P on an output argument" should {
      "read them as H with P in either order" in {
        for (reporters <- Seq("HP", "PH")) {
          consoleReporter(s"-o$reporters") shouldBe ProgressAndHumanReadable(Set.empty, Set.empty)
          fileReporter(s"-f$reporters") shouldBe ProgressAndHumanReadable(Set.empty, Set.empty)
        }
      }

      "hold every character that H takes on an -oHP" in {
        consoleReporter("-oHPwdcxeomr") shouldBe ProgressAndHumanReadable(withoutColourWithDurations, OutputFilter.values.toSet)
      }

      "hold every character that H takes, and t, on an -fHP" in {
        fileReporter("-fHPwdtcxeomr") shouldBe ProgressAndHumanReadable(OutputFormatting.values.toSet, OutputFilter.values.toSet)
      }
    }

    "given -fJ followed by a path" should {
      "write JSON output to the path, wherever the module selector stands" in {
        val withJsonReport = expected(fileReporters = Seq((json, os.sub / "report.json")))
        consolidationArguments("core.test", "-fJ", "report.json") shouldBe withJsonReport
        consolidationArguments("-fJ", "report.json", "core.test") shouldBe withJsonReport
      }

      "keep the meaning of -oH beside it" in {
        consolidationArguments("-oH", "-fJ", "report.json", "core.test") shouldBe expected(Some(humanReadable), Seq((json, os.sub / "report.json")))
      }

      "keep an absolute path" in {
        val absolute = os.pwd / "elsewhere" / "report.json"
        fileReporters("-fJ", absolute.toString) shouldBe Seq((json, absolute))
      }

      "keep a file name beginning with - that follows a ./" in {
        fileReporters("-fJ", "./-report.json") shouldBe Seq((json, os.sub / "-report.json"))
      }

      "remove the path's . and .. segments" in {
        fileReporters("-fJ", "reports/../out/./report.json") shouldBe Seq((json, os.sub / "out" / "report.json"))
      }
    }

    "given several -f, each followed by its own path" should {
      "write to each path, in the order given" in {
        fileReporters("-fH", "tests.txt", "-fJ", "report.json", "-fHw", "other.txt", "-fJc", "other.json") shouldBe Seq(
          (humanReadable, os.sub / "tests.txt"),
          (json, os.sub / "report.json"),
          (HumanReadable(Set(OutputFormatting.WithoutColour), Set.empty), os.sub / "other.txt"),
          (Json(Set(OutputFilter.SucceededTests)), os.sub / "other.json")
        )
      }
    }

    "given an -f with nothing after it" should {
      "reject it as missing its path" in {
        for (argument <- Seq("-fJ", "-fP", "-fHP", "-fHw")) {
          rejection("core.test", argument) shouldBe ScalatestCommandException.OutputPathMissing("-f")
        }
      }
    }

    "given an -f followed by an invalid path" should {
      "reject it, naming the path" in {
        rejection("core.test", "-fH", "tests\u0000.txt") should matchPattern {
          case ScalatestCommandException.OutputPathInvalid("tests\u0000.txt", _) =>
        }
      }

      "reject an absolute path that resolves above the filesystem root, naming the path" in {
        val aboveRoot = "/a/../../../tests.txt"
        rejection("core.test", "-fH", aboveRoot) shouldBe
          ScalatestCommandException.OutputPathInvalid(aboveRoot, "resolves above the filesystem root")
      }
    }

    "given an -f with a -- after it" should {
      "reject it as missing its path, not take the -- as its path" in {
        for (argument <- Seq("-fJ", "-fH")) {
          rejection("core.test", argument, "--", "-n", "samples.Fast") should matchPattern { case ScalatestCommandException.OutputPathMissing(_) => }
        }
      }
    }

    "given an -f followed by an argument beginning with -" should {
      "reject it as missing its path, not take the argument as its path" in {
        for (argument <- Seq("-Dcolour=blue", "-n", "-P4", "-report.json")) {
          rejection("core.test", "-fJ", argument) should matchPattern { case ScalatestCommandException.OutputPathMissing(_) => }
        }
      }
    }

    "given no module selector" should {
      "hold no module selectors" in {
        consolidationArguments("-oH") shouldBe expected(Some(humanReadable), moduleSelectors = Nil)
      }
    }

    "given an output argument scalatest/test does not take" should {
      "reject an -o holding J after H, naming the J" in {
        rejection("core.test", "-oHJ") shouldBe ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.HumanReadable, "J")
      }

      "reject an -f holding J before P, naming the P" in {
        rejection("core.test", "-fJP", "tests.txt") shouldBe ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.Json, "P")
      }

      "reject an -fJ holding formatting characters, naming them" in {
        rejection("core.test", "-fJwdc", "tests.txt") shouldBe ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.Json, "wd")
      }

      "reject a P holding d, naming the d" in {
        rejection("core.test", "-oPd") shouldBe ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.ProgressOnConsole, "d")
        rejection("core.test", "-fPd", "tests.txt") shouldBe ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.Progress, "d")
      }

      "reject an -oP holding filtering characters, naming them" in {
        rejection("core.test", "-oPwcxeomr") shouldBe ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.ProgressOnConsole, "cxeomr")
      }

      "reject an -oH holding t, naming the t" in {
        rejection("core.test", "-oHt") shouldBe ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.HumanReadable, "t")
      }

      "reject an -fJ holding t, naming the t" in {
        rejection("core.test", "-fJt", "tests.json") shouldBe ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.Json, "t")
      }

      "reject H with P holding J, naming the J" in {
        rejection("core.test", "-oHPJ") shouldBe
          ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.ProgressAndHumanReadableOnConsole, "J")
        rejection("core.test", "-fPHJ", "tests.txt") shouldBe
          ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.ProgressAndHumanReadable, "J")
      }

      "reject an -f that does not name an output, naming it" in {
        for (argument <- Seq("-f", "-fcd")) {
          rejection("core.test", argument, "tests.txt") shouldBe ScalatestCommandException.UnexpectedArgument(argument)
        }
      }

      "reject an -f with a character before its H, naming the argument" in {
        rejection("core.test", "-fcwH", "tests.txt") shouldBe ScalatestCommandException.UnexpectedArgument("-fcwH")
      }

      "reject an -f holding a second H, naming the H" in {
        rejection("core.test", "-fHHwwcc", "tests.txt") shouldBe
          ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.HumanReadable, "H")
      }

      "reject an output argument holding any other character, upper or lower case, naming the character" in {
        rejection("core.test", "-oHC") shouldBe ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.HumanReadable, "C")
        rejection("core.test", "-oH-") shouldBe ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.HumanReadable, "-")
        rejection("core.test", "-fJy", "tests.txt") shouldBe ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.Json, "y")
      }

      "reject it beside output arguments scalatest/test takes, naming the character" in {
        rejection("core.test", "-oH", "-fJ", "report.json", "-fHq", "other.txt") shouldBe
          ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.HumanReadable, "q")
      }
    }

    "given any other argument beginning with -" should {
      "reject it, naming it" in {
        for (argument <- Seq("-e", "--halt-on-failure=true")) {
          rejection("core.test", argument) shouldBe ScalatestCommandException.UnexpectedArgument(argument)
        }
      }
    }

    "given two -o" should {
      "reject the second" in {
        rejection("core.test", "-oH", "-o") shouldBe ScalatestCommandException.DuplicateConsoleOutput
        rejection("core.test", "-o", "-oHw") shouldBe ScalatestCommandException.DuplicateConsoleOutput
      }
    }

    "given no --" should {
      "hold no test arguments" in {
        parsed("core.test", "-fJ", "report.json", "-o") shouldBe ((expected(Some(Noop), Seq((json, os.sub / "report.json"))), Arguments.Parsed()))
      }
    }

    "given a -- with nothing after it" should {
      "hold no test arguments" in {
        parsed("core.test", "--") shouldBe ((expected(), Arguments.Parsed()))
      }
    }

    "given test arguments after a --" should {
      "keep scalatest/test's own arguments before the --" in {
        consolidationArguments("-fJ", "report.json", "core.test", "-o", "--", "-n", "samples.Fast") shouldBe
          expected(Some(Noop), Seq((json, os.sub / "report.json")))
      }

      "hold each form it takes, with its values" in {
        val arguments = Seq(
          Seq("-Dcolour=blue"),
          Seq("-P4"),
          Seq("-n", "samples.Fast"),
          Seq("-l", "samples.Slow"),
          Seq("-m", "samples"),
          Seq("-w", "samples"),
          Seq("-F", "1.5"),
          Seq("-T", "2.5"),
          Seq("-t", "slow"),
          Seq("-z", "slow"),
          Seq("-S", "42"),
          Seq("-W", "60", "30")
        ).flatten
        testArguments(arguments*) shouldBe ParsedScalaTestArguments.of(arguments*)
      }

      "hold each -s" in {
        testArguments("-s", "samples.Beta1", "-s", "samples.Alpha1").args shouldBe Seq("-s", "samples.Beta1", "-s", "samples.Alpha1")
      }

      "read a value that looks like a flag as the value of the flag before it" in {
        testArguments("-z", "-oD", "-l", "foo").args shouldBe Seq("-z", "-oD", "-l", "foo")
      }

      "hold one -P, with its thread count, where a -P alone stands before or after it" in {
        testArguments("-P", "-P4").args shouldBe Seq("-P4")
        testArguments("-P4", "-P").args shouldBe Seq("-P4")
      }

      "hold a -PC, which does not limit the thread count" in {
        testArguments("-PC").args shouldBe Seq("-PC")
      }
    }

    "given a test argument scalatest/test does not take" should {
      "reject a ScalaTest flag outside those it takes, naming the flag" in {
        testArgumentRejection("-oD") shouldBe ScalatestCommandException.UnexpectedTestArgument("-oD")
      }

      "reject an argument ScalaTest does not recognise, naming it" in {
        for (argument <- Seq("--unknown", "foo", "-x", "-nfoo")) {
          testArgumentRejection(argument) shouldBe ScalatestCommandException.UnexpectedTestArgument(argument)
        }
      }

      "reject a second --, naming it" in {
        testArgumentRejection("-n", "samples.Fast", "--") shouldBe ScalatestCommandException.UnexpectedTestArgument("--")
      }

      "reject a flag short of the values ScalaTest's runner takes with it, naming the flag" in {
        flagOfInvalidTestArgument("-n") shouldBe "-n"
        flagOfInvalidTestArgument("-l", "samples.Slow", "-z") shouldBe "-z"
        flagOfInvalidTestArgument("-W", "60") shouldBe "-W"
      }

      "reject a flag followed by a value ScalaTest's runner does not accept, naming the flag" in {
        val flagsAndValues = Seq(
          Seq("-W", "soon", "later"),
          Seq("-W", "60", "later"),
          Seq("-W", "60", "1.5"),
          Seq("-F", "fast"),
          Seq("-T", "soon"),
          Seq("-S", "seed"),
          Seq("-S", "1.5")
        )
        for (flagAndValues <- flagsAndValues) {
          flagOfInvalidTestArgument(flagAndValues*) shouldBe flagAndValues.head
        }
      }

      "reject a -W value too large for an Int, which ScalaTest's runner does not accept, naming the flag" in {
        flagOfInvalidTestArgument("-W", "3000000000", "60") shouldBe "-W"
        flagOfInvalidTestArgument("-W", "60", "3000000000") shouldBe "-W"
      }

      "reject a -D without a config map entry joined to it, naming the flag" in {
        for (argument <- Seq("-D", "-Dcolour", "-D=blue", "-Dcolour=")) {
          flagOfInvalidTestArgument(argument) shouldBe "-D"
        }
      }

      "reject a -P alone, naming it" in {
        flagOfInvalidTestArgument("-P") shouldBe "-P"
      }

      "reject a -P with anything but a thread count or a C joined to it, naming the flag" in {
        for (argument <- Seq("-P0", "-Pfoo", "-PS", "-P-4", "-PC4")) {
          flagOfInvalidTestArgument(argument) shouldBe "-P"
        }
      }

      "reject a -P alone followed by a -P that sorts suites, naming the flag" in {
        flagOfInvalidTestArgument("-P", "-PS") shouldBe "-P"
      }
    }

    "given --halt-on-failure after the --" should {
      "reject it as a test argument, naming it" in {
        testArgumentRejection("--halt-on-failure") shouldBe ScalatestCommandException.UnexpectedTestArgument("--halt-on-failure")
      }
    }

    "given --worker-halt-on-failure after the --" should {
      "reject it as a test argument, naming it" in {
        testArgumentRejection("--worker-halt-on-failure") shouldBe ScalatestCommandException.UnexpectedTestArgument("--worker-halt-on-failure")
      }
    }

    "given a test argument's flag before the --" should {
      "reject it alone, naming it" in {
        for (flag <- testArgumentFlags) {
          rejection("core.test", flag, "--", "-n", "samples.Fast") shouldBe ScalatestCommandException.UnexpectedArgument(flag)
        }
      }

      "reject it with its value joined to it, naming it" in {
        for (argument <- Seq("-Dcolour=blue", "-P4")) {
          rejection("core.test", argument, "--", "-n", "samples.Fast") shouldBe ScalatestCommandException.UnexpectedArgument(argument)
        }
      }

      "reject it where no -- is given, naming it" in {
        rejection("core.test", "-n", "samples.Fast") shouldBe ScalatestCommandException.UnexpectedArgument("-n")
      }

      "name it, not a later test argument scalatest/test does not take" in {
        rejection("-n", "samples.Fast", "core.test", "--", "-oD") shouldBe ScalatestCommandException.UnexpectedArgument("-n")
      }
    }
  }
}
