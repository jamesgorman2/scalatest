package org.scalatest.mill

import java.io.IOException
import java.nio.file.Paths
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ScalaTestArgument
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class TestCommandFailureSpec extends AnyWordSpec with should.Matchers {

  private val jsonPath = Paths.get("out", "report.json")

  private val humanReadablePath = Paths.get("out", "tests.txt")

  private val jsonFile = ConsolidatedOutputFile(jsonPath, OutputLetter.Json)

  private val humanReadableFile = ConsolidatedOutputFile(humanReadablePath, OutputLetter.HumanReadable)

  private val noSpaceLeft = new IOException("no space left")

  "A test command failure's message" when {
    "an -f has no path after it" should {
      "say the -f takes a path, naming it" in {
        TestCommandFailure.OutputPathMissing("-fHw").message shouldBe "The test command's -fHw takes a path, but none follows it: -fHw"
      }
    }

    "an -f is followed by a path that is not a valid path" should {
      "say the -f takes a path, naming it, why the path is not valid and the path" in {
        TestCommandFailure.OutputPathInvalid("-fH", "tests?.txt", "Illegal char <?>").message shouldBe
          "The test command's -fH takes a path, but what follows it is not one (Illegal char <?>): tests?.txt"
      }
    }

    "an argument is unexpected" should {
      "say which output arguments the command takes, with their output letters and characters, naming the argument" in {
        TestCommandFailure.UnexpectedArgument("-oJ").message shouldBe
          "The test command takes at most one -o and any number of -f, each -f followed by a path. " +
          "An -o holds no output letter, H, P, or H with P. An -f holds J, H, P, or H with P. " +
          "Either may also hold the formatting characters w and d and the filtering characters c, x, e, o, m and r. " +
          "It was given: -oJ"
      }
    }

    "two -f name one file" should {
      "name both arguments and the file" in {
        TestCommandFailure.OutputFilesNamingOneFile("-fH", "-fJ", jsonPath).message shouldBe
          s"The test command takes at most one -f naming each file, but its -fH and -fJ both name $jsonPath"
      }
    }

    "a framework argument's flag is among the test command's own arguments" should {
      "say the flags are taken only after a second --, naming the argument" in {
        TestCommandFailure.FrameworkArgumentAmongOwnArguments("-n").message shouldBe
          "The test command takes ScalaTest's -D, -n, -l, -P, -m, -w, -F, -T, -t, -z, -S and -W only as framework arguments, " +
          "after a second --, but was given among its own arguments: -n"
      }
    }

    "a framework argument is not one the test command passes on" should {
      "say which framework arguments the command takes, naming the argument" in {
        TestCommandFailure.FrameworkArgumentNotPassedOn("-oD").message shouldBe
          "The test command takes only ScalaTest's -D, -n, -l, -P, -m, -w, -F, -T, -t, -z, -S and -W as framework arguments, " +
          "each with the values ScalaTest's runner takes with it, but was given: -oD"
      }
    }

    "no module selector is given" should {
      "say the command takes one or more" in {
        TestCommandFailure.NoModuleSelector.message shouldBe "The test command takes one or more module selectors, but was given none"
      }
    }

    "a module selector resolves to no test module" should {
      "name the selector" in {
        TestCommandFailure.ModuleSelectorsWithNoTestModule(Seq(ModuleSelectorFailure.NoTestModule(ModuleSelectorArgument("core")))).message shouldBe
          "Module selector core resolves to no test module"
      }
    }

    "a module selector resolves to no module" should {
      "name the selector and Mill's error" in {
        TestCommandFailure
          .ModuleSelectorsWithNoTestModule(Seq(ModuleSelectorFailure.Unresolved(ModuleSelectorArgument("missing"), "Cannot resolve missing")))
          .message shouldBe "Module selector missing resolves to no module: Cannot resolve missing"
      }
    }

    "several module selectors resolve to no test module" should {
      "name each selector, on its own line, in the order given" in {
        TestCommandFailure
          .ModuleSelectorsWithNoTestModule(
            Seq(
              ModuleSelectorFailure.NoTestModule(ModuleSelectorArgument("util")),
              ModuleSelectorFailure.Unresolved(ModuleSelectorArgument("missing"), "Cannot resolve missing"),
              ModuleSelectorFailure.NoTestModule(ModuleSelectorArgument("core"))
            )
          )
          .message shouldBe
          Seq(
            "Module selector util resolves to no test module",
            "Module selector missing resolves to no module: Cannot resolve missing",
            "Module selector core resolves to no test module"
          ).mkString("\n")
      }
    }

    "the test command cannot run selected test modules" should {
      "name each module, on its own line, with why the test command cannot run it" in {
        TestCommandFailure
          .CannotRunModules(
            Seq(
              CannotRunReason.NotJvm(ModuleName("js.test")),
              CannotRunReason.WithoutThisRelease(ModuleName("munit.test")),
              CannotRunReason.UnrecognisedArguments(
                ModuleName("args.test"),
                Seq(ScalaTestArgument.Unrecognised("-x"), ScalaTestArgument.Unrecognised("--not-a-scalatest-argument"))
              )
            ),
            Seq.empty
          )
          .message shouldBe
          Seq(
            "The test command cannot run these selected test modules:",
            "  js.test is a Scala.js or Native test module",
            s"  munit.test does not depend on com.edc:scalatest-core_3 at ${Consolidation.scalaTestVersion}, " +
              "the release of this fork that the Mill plugin belongs to",
            "  args.test's testArgsDefault holds -x and --not-a-scalatest-argument, which ScalaTest does not recognise"
          ).mkString("\n")
      }

      "also name, after them, each module whose tests cannot start, with each line of its failure beneath it" in {
        TestCommandFailure
          .CannotRunModules(
            Seq(CannotRunReason.NotJvm(ModuleName("js.test"))),
            Seq(
              FailedModuleCheck(ModuleName("broken.test"), "Resolution failed for 1 modules:\n  com.example:absent_3:0.0.1 not found"),
              FailedModuleCheck(ModuleName("unread.test"), "unread.test.testArgsDefault testArgsDefault fails")
            )
          )
          .message shouldBe
          Seq(
            "The test command cannot run these selected test modules:",
            "  js.test is a Scala.js or Native test module",
            "The tests of these selected test modules cannot start:",
            "  broken.test:",
            "    Resolution failed for 1 modules:",
            "      com.example:absent_3:0.0.1 not found",
            "  unread.test:",
            "    unread.test.testArgsDefault testArgsDefault fails"
          ).mkString("\n")
      }
    }

    "the tests of selected modules failed" should {
      "name the one module that failed" in {
        TestCommandFailure.ModulesFailed(Seq(ModuleName("broken.test"))).message shouldBe "The tests of broken.test failed"
      }

      "name each module that failed" in {
        TestCommandFailure.ModulesFailed(Seq(ModuleName("alpha.test"), ModuleName("broken.test"), ModuleName("core.test"))).message shouldBe
          "The tests of alpha.test, broken.test and core.test failed"
      }
    }

    "an output file's path is a folder" should {
      "name the path and the -f that names it" in {
        TestCommandFailure.OutputPathIsFolder(jsonFile).message shouldBe
          s"The test command cannot delete $jsonPath, the file -fJ names: it is a folder"
        TestCommandFailure.OutputPathIsFolder(humanReadableFile).message shouldBe
          s"The test command cannot delete $humanReadablePath, the file -fH names: it is a folder"
      }
    }

    "an output file is not deleted" should {
      "name the path, the -f that names it and the cause" in {
        TestCommandFailure.OutputFileNotDeleted(jsonFile, new IOException("locked")).message shouldBe
          s"The test command cannot delete $jsonPath, the file -fJ names: java.io.IOException: locked"
        TestCommandFailure.OutputFileNotDeleted(humanReadableFile, new IOException("locked")).message shouldBe
          s"The test command cannot delete $humanReadablePath, the file -fH names: java.io.IOException: locked"
      }
    }

    "an output file is not written" should {
      "name the output, the path, the -f that names it and the cause" in {
        TestCommandFailure.OutputFilesNotWritten(Seq(OutputFileNotWritten(jsonFile, noSpaceLeft, None))).message shouldBe
          s"The test command cannot write its JSON output to $jsonPath, the file -fJ names: java.io.IOException: no space left"
        TestCommandFailure.OutputFilesNotWritten(Seq(OutputFileNotWritten(humanReadableFile, noSpaceLeft, None))).message shouldBe
          s"The test command cannot write its human-readable output to $humanReadablePath, the file -fH names: java.io.IOException: no space left"
      }

      "also name the failed delete of the partly written file" in {
        TestCommandFailure.OutputFilesNotWritten(Seq(OutputFileNotWritten(jsonFile, noSpaceLeft, Some(new IOException("locked"))))).message shouldBe
          s"The test command cannot write its JSON output to $jsonPath, the file -fJ names: java.io.IOException: no space left" +
            "; it cannot delete the partly written file either: java.io.IOException: locked"
      }
    }

    "several output files are not written" should {
      "name each, one to a line, in the order given" in {
        val failures = Seq(
          OutputFileNotWritten(humanReadableFile, noSpaceLeft, None),
          OutputFileNotWritten(jsonFile, noSpaceLeft, None)
        )
        TestCommandFailure.OutputFilesNotWritten(failures).message shouldBe
          s"The test command cannot write its human-readable output to $humanReadablePath, the file -fH names: java.io.IOException: no space left\n" +
            s"The test command cannot write its JSON output to $jsonPath, the file -fJ names: java.io.IOException: no space left"
      }
    }
  }
}
