package org.scalatest.mill

import java.nio.file.Path
import java.nio.file.Paths
import org.scalatest.consolidation.FilteringCharacter
import org.scalatest.consolidation.FormattingCharacter
import org.scalatest.consolidation.ScalaTestArgument
import org.scalatest.matchers.should
import org.scalatest.mill.OutputLetter.HumanReadable
import org.scalatest.mill.OutputLetter.Json
import org.scalatest.mill.OutputLetter.Progress
import org.scalatest.wordspec.AnyWordSpec

final class TestCommandArgumentsSpec extends AnyWordSpec with should.Matchers {

  private val workspaceRoot: Path = Paths.get("workspace").toAbsolutePath

  private def parsed(arguments: String*): TestCommandArguments =
    TestCommandArguments.parse(arguments, workspaceRoot).fold(rejection => fail(s"${arguments.mkString(" ")} was rejected: ${rejection.message}"), identity)

  private val coreTest: Seq[ModuleSelectorArgument] = Seq(ModuleSelectorArgument("core.test"))

  private def expected(
      stdoutCharacters: OutputCharacters = TestCommandArguments.defaultStdoutCharacters,
      outputFiles: Seq[OutputFile] = Nil,
      moduleSelectors: Seq[ModuleSelectorArgument] = coreTest,
      classGlobs: Seq[ClassGlob] = Nil
  ): TestCommandArguments =
    TestCommandArguments(moduleSelectors, stdoutCharacters, outputFiles, classGlobs, frameworkArguments = Nil)

  private def inWorkspace(path: String): Path = workspaceRoot.resolve(path)

  private val jsonReport: OutputFile = OutputFile("-fJ", OutputCharacters(Set(Json)), inWorkspace("report.json"))

  private val noOutputLetter: OutputCharacters = OutputCharacters(Set.empty)

  private def rejection(arguments: String*): TestCommandFailure =
    TestCommandArguments.parse(arguments, workspaceRoot).left.getOrElse(fail(s"${arguments.mkString(" ")} was accepted"))

  private def stdoutCharacters(arguments: String*): OutputCharacters = parsed(("core.test" +: arguments)*).stdoutCharacters

  private def outputFiles(arguments: String*): Seq[OutputFile] = parsed(("core.test" +: arguments)*).outputFiles

  private def charactersOfOutputFile(argument: String): OutputCharacters = outputFiles(argument, "tests.txt").map(_.characters).head

  private def classGlobs(arguments: String*): Seq[String] = parsed(arguments*).classGlobs.map(_.text)

  private def frameworkArguments(arguments: String*): Seq[Seq[String]] = parsed(arguments*).frameworkArguments.map(_.arguments)

  private def frameworkArgumentRejection(frameworkArguments: String*): TestCommandFailure =
    rejection(("core.test" +: "--" +: "--" +: frameworkArguments)*)

  "The test command's arguments" when {
    "given no output argument" should {
      "read stdout as -oHP, and name no file" in {
        parsed("core.test") shouldBe expected(stdoutCharacters = OutputCharacters(Set(HumanReadable, Progress)))
      }
    }

    "given -oH" should {
      "take stdout as writing human-readable output, wherever it is given" in {
        val withHumanReadableOutput = expected(stdoutCharacters = OutputCharacters(Set(HumanReadable)))
        parsed("core.test", "-oH") shouldBe withHumanReadableOutput
        parsed("-oH", "core.test") shouldBe withHumanReadableOutput
      }
    }

    "given an -o with no output letter" should {
      "take stdout as writing no human-readable output, whatever characters the -o holds" in {
        stdoutCharacters("-o") shouldBe noOutputLetter
        stdoutCharacters("-ow").writesHumanReadableOutput shouldBe false
        stdoutCharacters("-oc").writesHumanReadableOutput shouldBe false
      }
    }

    "given an -o holding P" should {
      "accept -oP, which writes no human-readable output" in {
        stdoutCharacters("-oP") shouldBe OutputCharacters(Set(Progress))
        stdoutCharacters("-oP").writesHumanReadableOutput shouldBe false
      }

      "accept -oHP, which writes human-readable output" in {
        stdoutCharacters("-oHP").writesHumanReadableOutput shouldBe true
      }
    }

    "given formatting and filtering characters on an output argument" should {
      "read w as no colour and d as durations" in {
        stdoutCharacters("-oHw").formattingCharacters shouldBe Set(FormattingCharacter.WithoutColour)
        stdoutCharacters("-oHd").formattingCharacters shouldBe Set(FormattingCharacter.Durations)
      }

      "read each filtering character as the kind of node or message it names" in {
        val namedByCharacter = Seq(
          "c" -> FilteringCharacter.SucceededTests,
          "x" -> FilteringCharacter.IgnoredTests,
          "e" -> FilteringCharacter.PendingTests,
          "o" -> FilteringCharacter.InfoMessages,
          "m" -> FilteringCharacter.MarkupMessages,
          "r" -> FilteringCharacter.PendingScopes
        )
        for ((character, filtering) <- namedByCharacter) {
          stdoutCharacters(s"-oH$character").filteringCharacters shouldBe Set(filtering)
        }
      }

      "hold them all on one argument, beside its output letters" in {
        stdoutCharacters("-oHwdcxeomr") shouldBe OutputCharacters(Set(HumanReadable), FormattingCharacter.values.toSet, FilteringCharacter.values.toSet)
      }

      "hold them on an -f" in {
        charactersOfOutputFile("-fHwc") shouldBe
          OutputCharacters(Set(HumanReadable), Set(FormattingCharacter.WithoutColour), Set(FilteringCharacter.SucceededTests))
        charactersOfOutputFile("-fJwdc") shouldBe OutputCharacters(Set(Json), FormattingCharacter.values.toSet, Set(FilteringCharacter.SucceededTests))
      }
    }

    "given output letters and characters in another order or repeated" should {
      "read them as the same set" in {
        stdoutCharacters("-oPH") shouldBe stdoutCharacters("-oHP")
        for (variant <- Seq("-fHcw", "-fcwH", "-fHHwwcc")) {
          charactersOfOutputFile(variant) shouldBe charactersOfOutputFile("-fHwc")
        }
      }
    }

    "given -fJ followed by a path" should {
      "name the file at the path, resolved against the workspace root, wherever the module selector stands" in {
        val withJsonReport = expected(outputFiles = Seq(jsonReport))
        parsed("core.test", "-fJ", "report.json") shouldBe withJsonReport
        parsed("-fJ", "report.json", "core.test") shouldBe withJsonReport
      }

      "keep the meaning of -oH or a bare -o beside it" in {
        parsed("-oH", "-fJ", "report.json", "core.test").stdoutCharacters shouldBe OutputCharacters(Set(HumanReadable))
        parsed("core.test", "-fJ", "report.json", "-o").stdoutCharacters shouldBe noOutputLetter
      }

      "keep an absolute path" in {
        val absolute = Paths.get("elsewhere", "report.json").toAbsolutePath
        outputFiles("-fJ", absolute.toString).map(_.path) shouldBe Seq(absolute)
      }

      "remove the path's . and .. segments" in {
        outputFiles("-fJ", "reports/../out/./report.json").map(_.path) shouldBe Seq(inWorkspace("out").resolve("report.json"))
      }
    }

    "given -fH, -fP or -fHP followed by a path" should {
      "name the file at the path" in {
        outputFiles("-fH", "tests.txt", "-fP", "progress.txt", "-fPH", "both.txt") shouldBe Seq(
          OutputFile("-fH", OutputCharacters(Set(HumanReadable)), inWorkspace("tests.txt")),
          OutputFile("-fP", OutputCharacters(Set(Progress)), inWorkspace("progress.txt")),
          OutputFile("-fPH", OutputCharacters(Set(HumanReadable, Progress)), inWorkspace("both.txt"))
        )
      }
    }

    "given several -f, each naming its own file" should {
      "name each file, in the order given" in {
        outputFiles("-fH", "tests.txt", "-fJ", "report.json", "-fHw", "other.txt").map(file => (file.argument, file.path)) shouldBe Seq(
          ("-fH", inWorkspace("tests.txt")),
          ("-fJ", inWorkspace("report.json")),
          ("-fHw", inWorkspace("other.txt"))
        )
      }
    }

    "given two -f that name one file" should {
      "reject the second, naming both arguments and the file" in {
        rejection("core.test", "-fH", "tests.txt", "-fH", "tests.txt") shouldBe
          TestCommandFailure.OutputFilesNamingOneFile("-fH", "-fH", inWorkspace("tests.txt"))
        rejection("core.test", "-fH", "tests.txt", "-fJ", "tests.txt") shouldBe
          TestCommandFailure.OutputFilesNamingOneFile("-fH", "-fJ", inWorkspace("tests.txt"))
        rejection("core.test", "-fJ", "report.json", "-fJ", "report.json") shouldBe
          TestCommandFailure.OutputFilesNamingOneFile("-fJ", "-fJ", inWorkspace("report.json"))
      }

      "reject them where their paths differ only in . and .. segments" in {
        rejection("core.test", "-fH", "tests.txt", "-fJ", "reports/../tests.txt") shouldBe
          TestCommandFailure.OutputFilesNamingOneFile("-fH", "-fJ", inWorkspace("tests.txt"))
        rejection("core.test", "-fH", "./tests.txt", "-fP", "tests.txt") shouldBe
          TestCommandFailure.OutputFilesNamingOneFile("-fH", "-fP", inWorkspace("tests.txt"))
      }

      "reject a relative path beside the absolute path it resolves to" in {
        rejection("core.test", "-fH", "tests.txt", "-fHw", inWorkspace("tests.txt").toString) shouldBe
          TestCommandFailure.OutputFilesNamingOneFile("-fH", "-fHw", inWorkspace("tests.txt"))
      }
    }

    "given an -f with nothing after it" should {
      "reject it as missing its path, naming it" in {
        for (argument <- Seq("-fJ", "-fH", "-fP", "-fHP", "-fHw")) {
          rejection("core.test", argument) shouldBe TestCommandFailure.OutputPathMissing(argument)
        }
      }
    }

    "given an -f followed by a path that is not a valid path" should {
      "reject it, naming the argument and the path" in {
        rejection("core.test", "-fH", "tests\u0000.txt") should matchPattern {
          case TestCommandFailure.OutputPathInvalid("-fH", "tests\u0000.txt", _) =>
        }
      }
    }

    "given an -f with a -- after it" should {
      "reject it as missing its path, not take the -- as its path" in {
        rejection("core.test", "-fJ", "--", "samples.Alpha1") shouldBe TestCommandFailure.OutputPathMissing("-fJ")
        rejection("core.test", "-fH", "--", "samples.Alpha1") shouldBe TestCommandFailure.OutputPathMissing("-fH")
      }
    }

    "given a second -fJ" should {
      "name each file, in the order given" in {
        outputFiles("-fJ", "report.json", "-fJc", "other.json") shouldBe Seq(
          jsonReport,
          OutputFile("-fJc", OutputCharacters(Set(Json), filteringCharacters = Set(FilteringCharacter.SucceededTests)), inWorkspace("other.json"))
        )
      }
    }

    "given no module selector" should {
      "return no module selectors, leaving their check to module selection" in {
        parsed("-oH") shouldBe expected(stdoutCharacters = OutputCharacters(Set(HumanReadable)), moduleSelectors = Nil)
      }
    }

    "given an output argument the test command does not take" should {
      "reject an -o holding J, naming it" in {
        for (argument <- Seq("-oJ", "-oHJ", "-oPJ")) {
          rejection("core.test", argument) shouldBe TestCommandFailure.UnexpectedArgument(argument)
        }
      }

      "reject an -f holding J beside H or P, naming it" in {
        for (argument <- Seq("-fJH", "-fJP", "-fHPJ")) {
          rejection("core.test", argument, "tests.txt") shouldBe TestCommandFailure.UnexpectedArgument(argument)
        }
      }

      "reject an -f holding no output letter, naming it" in {
        for (argument <- Seq("-f", "-fw", "-fcd")) {
          rejection("core.test", argument, "tests.txt") shouldBe TestCommandFailure.UnexpectedArgument(argument)
        }
      }

      "reject an output argument holding any other character, upper or lower case, naming it" in {
        for (argument <- Seq("-oD", "-oHz", "-oHC", "-oH-", "-fHC", "-fJy")) {
          rejection("core.test", argument, "tests.txt") shouldBe TestCommandFailure.UnexpectedArgument(argument)
        }
      }

      "reject it beside output arguments the test command takes, naming it" in {
        rejection("core.test", "-oH", "-fJ", "report.json", "-fHq", "other.txt") shouldBe TestCommandFailure.UnexpectedArgument("-fHq")
      }
    }

    "given any other argument beginning with -" should {
      "reject it, naming it" in {
        for (argument <- Seq("-e", "--halt-on-failure")) {
          rejection("core.test", argument) shouldBe TestCommandFailure.UnexpectedArgument(argument)
        }
      }
    }

    "given two -o" should {
      "reject the second, naming it" in {
        rejection("core.test", "-oH", "-o") shouldBe TestCommandFailure.UnexpectedArgument("-o")
        rejection("core.test", "-o", "-oHw") shouldBe TestCommandFailure.UnexpectedArgument("-oHw")
      }
    }

    "given no --" should {
      "hold no class globs and no framework arguments" in {
        parsed("core.test", "-fJ", "report.json", "-o") shouldBe expected(noOutputLetter, Seq(jsonReport))
      }
    }

    "given a -- with nothing after it" should {
      "hold no class globs and no framework arguments" in {
        parsed("core.test", "--") shouldBe expected()
      }
    }

    "given arguments after one --" should {
      "read them all as class globs, in the order given" in {
        classGlobs("core.test", "--", "samples.Beta1", "samples.Alpha*") shouldBe Seq("samples.Beta1", "samples.Alpha*")
      }

      "read an argument beginning with - as a class glob" in {
        classGlobs("core.test", "--", "-n", "-oD") shouldBe Seq("-n", "-oD")
      }

      "hold no framework arguments" in {
        parsed("core.test", "--", "samples.Alpha1").frameworkArguments shouldBe empty
      }

      "keep the test command's own arguments before the --" in {
        val arguments = parsed("-fJ", "report.json", "core.test", "-o", "--", "samples.Alpha1")
        (arguments.moduleSelectors, arguments.stdoutCharacters, arguments.outputFiles) shouldBe ((coreTest, noOutputLetter, Seq(jsonReport)))
      }
    }

    "given arguments after a second --" should {
      "read those between the two as class globs and those after the second as framework arguments" in {
        val arguments = parsed("core.test", "--", "samples.Alpha*", "--", "-z", "slow")
        arguments.classGlobs.map(_.text) shouldBe Seq("samples.Alpha*")
        arguments.frameworkArguments shouldBe Seq(ScalaTestArgument.Flagged("-z", Seq("-z", "slow")))
      }

      "hold no class globs where nothing stands between the two" in {
        val arguments = parsed("core.test", "--", "--", "-n", "samples.Fast")
        arguments.classGlobs shouldBe empty
        arguments.frameworkArguments shouldBe Seq(ScalaTestArgument.Flagged("-n", Seq("-n", "samples.Fast")))
      }

      "hold no framework arguments where nothing follows the second" in {
        parsed("core.test", "--", "samples.Alpha1", "--") shouldBe expected(classGlobs = Seq(ClassGlob("samples.Alpha1")))
      }
    }

    "given framework arguments of each form the test command passes on" should {
      "split them by flag, each with its values, in the order given" in {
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
        )
        frameworkArguments(("core.test" +: "--" +: "--" +: arguments.flatten)*) shouldBe arguments
      }

      "read a value that looks like a flag as the value of the flag before it" in {
        frameworkArguments("core.test", "--", "--", "-z", "-oD", "-l", "foo") shouldBe Seq(Seq("-z", "-oD"), Seq("-l", "foo"))
      }
    }

    "given a framework argument the test command does not pass on" should {
      "reject a ScalaTest flag outside those it passes on, naming the flag" in {
        frameworkArgumentRejection("-oD") shouldBe TestCommandFailure.FrameworkArgumentNotPassedOn("-oD")
        frameworkArgumentRejection("-s", "samples.Alpha1") shouldBe TestCommandFailure.FrameworkArgumentNotPassedOn("-s")
      }

      "reject an argument ScalaTest does not recognise, naming it" in {
        for (argument <- Seq("--unknown", "foo", "-x", "-nfoo")) {
          frameworkArgumentRejection(argument) shouldBe TestCommandFailure.FrameworkArgumentNotPassedOn(argument)
        }
      }

      "reject a flag short of the values ScalaTest's runner takes with it, naming the flag" in {
        frameworkArgumentRejection("-n") shouldBe TestCommandFailure.FrameworkArgumentNotPassedOn("-n")
        frameworkArgumentRejection("-l", "samples.Slow", "-z") shouldBe TestCommandFailure.FrameworkArgumentNotPassedOn("-z")
        frameworkArgumentRejection("-W", "60") shouldBe TestCommandFailure.FrameworkArgumentNotPassedOn("-W")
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
          frameworkArgumentRejection(flagAndValues*) shouldBe TestCommandFailure.FrameworkArgumentNotPassedOn(flagAndValues.head)
        }
      }

      "reject a -W value too large for an Int, which ScalaTest's runner does not accept, naming the flag" in {
        frameworkArgumentRejection("-W", "3000000000", "60") shouldBe TestCommandFailure.FrameworkArgumentNotPassedOn("-W")
        frameworkArgumentRejection("-W", "60", "3000000000") shouldBe TestCommandFailure.FrameworkArgumentNotPassedOn("-W")
      }

      "reject a -D without a config map entry joined to it, naming it" in {
        for (argument <- Seq("-D", "-Dcolour", "-D=blue", "-Dcolour=")) {
          frameworkArgumentRejection(argument) shouldBe TestCommandFailure.FrameworkArgumentNotPassedOn(argument)
        }
      }

      "reject a -P alone, naming it" in {
        frameworkArgumentRejection("-P") shouldBe TestCommandFailure.FrameworkArgumentNotPassedOn("-P")
      }

      "reject a -P with anything but a thread count joined to it, naming it" in {
        for (argument <- Seq("-P0", "-Pfoo", "-PS", "-P-4")) {
          frameworkArgumentRejection(argument) shouldBe TestCommandFailure.FrameworkArgumentNotPassedOn(argument)
        }
      }

      "reject a third --, naming it" in {
        rejection("core.test", "--", "samples.Alpha1", "--", "-n", "samples.Fast", "--") shouldBe TestCommandFailure.FrameworkArgumentNotPassedOn("--")
      }

      "name the first such argument" in {
        frameworkArgumentRejection("-n", "samples.Fast", "-oD", "foo") shouldBe TestCommandFailure.FrameworkArgumentNotPassedOn("-oD")
      }
    }

    "given a framework argument's flag among the test command's own arguments" should {
      "reject it alone, naming it" in {
        for (flag <- AllowedFlag.values.map(_.text)) {
          rejection("core.test", flag, "--", "samples.Alpha1") shouldBe TestCommandFailure.FrameworkArgumentAmongOwnArguments(flag)
        }
      }

      "reject it with its value joined to it, naming it" in {
        for (argument <- Seq("-Dcolour=blue", "-P4")) {
          rejection("core.test", argument, "--", "samples.Alpha1") shouldBe TestCommandFailure.FrameworkArgumentAmongOwnArguments(argument)
        }
      }

      "reject it where no -- is given, naming it" in {
        rejection("core.test", "-n", "samples.Fast") shouldBe TestCommandFailure.FrameworkArgumentAmongOwnArguments("-n")
      }

      "reject it as the path after an -f, naming it" in {
        rejection("core.test", "-fJ", "-Dcolour=blue") shouldBe TestCommandFailure.FrameworkArgumentAmongOwnArguments("-Dcolour=blue")
        rejection("core.test", "-fJ", "-n", "samples.Fast") shouldBe TestCommandFailure.FrameworkArgumentAmongOwnArguments("-n")
        rejection("core.test", "-fHw", "-n", "samples.Fast") shouldBe TestCommandFailure.FrameworkArgumentAmongOwnArguments("-n")
        rejection("core.test", "-fP", "-P4") shouldBe TestCommandFailure.FrameworkArgumentAmongOwnArguments("-P4")
      }

      "name it, not a later framework argument the test command does not pass on" in {
        rejection("-n", "samples.Fast", "core.test", "--", "--", "-oD") shouldBe TestCommandFailure.FrameworkArgumentAmongOwnArguments("-n")
      }
    }
  }
}
