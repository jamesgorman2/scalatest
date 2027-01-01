package org.scalatest.mill

import java.io.IOException
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.matchers.should
import org.scalatest.mill.arguments.ModuleSelectorArgument
import org.scalatest.mill.arguments.ReporterKind
import org.scalatest.mill.modules.ModuleSelectorFailure
import org.scalatest.mill.modules.ModuleStartFailure
import org.scalatest.mill.modules.NotTestModuleReason
import org.scalatest.mill.modules.dependencies.{ArtifactName, LibraryVersion, Organization, ResolvedDependency}
import org.scalatest.mill.output.files.OutputFileFailure
import org.scalatest.wordspec.AnyWordSpec

final class ScalatestCommandExceptionSpec extends AnyWordSpec with should.Matchers {

  private val jsonPath: os.Path = os.pwd / "out" / "report.json"

  private def lines(expected: String*): String = expected.mkString(System.lineSeparator())

  "The message of a failure of scalatest/test" when {
    "an -f has no path after it" should {
      "say a path must follow the -f, naming it" in {
        ScalatestCommandException.OutputPathMissing("-fHw").message shouldBe "scalatest/test: -fHw must be followed by a path"
      }
    }

    "an -f is followed by an invalid path" should {
      "name the path, and say why it is not valid" in {
        ScalatestCommandException.OutputPathInvalid("tests?.txt", "Illegal char <?>").message shouldBe
          "scalatest/test: tests?.txt is not a valid path: Illegal char <?>"
      }
    }

    "an argument is unexpected" should {
      "name the argument" in {
        ScalatestCommandException.UnexpectedArgument("-oJ").message shouldBe "scalatest/test: unexpected argument -oJ"
      }
    }

    "an output argument holds unexpected characters" should {
      "name the output and each character" in {
        ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.HumanReadable, "J").message shouldBe
          "scalatest/test: human readable output does not take J"
        ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.Progress, "cx").message shouldBe
          "scalatest/test: progress output does not take c or x"
        ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.ProgressOnConsole, "t").message shouldBe
          "scalatest/test: progress output on the console does not take t"
        ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.ProgressAndHumanReadable, "J").message shouldBe
          "scalatest/test: progress and human readable output does not take J"
        ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.ProgressAndHumanReadableOnConsole, "t").message shouldBe
          "scalatest/test: progress and human readable output on the console does not take t"
        ScalatestCommandException.UnexpectedOutputCharacters(ReporterKind.Json, "HPy").message shouldBe
          "scalatest/test: JSON output does not take H, P, or y"
      }
    }

    "two -o are given" should {
      "say it takes at most one" in {
        ScalatestCommandException.DuplicateConsoleOutput.message shouldBe "scalatest/test: takes at most one -o"
      }
    }

    "two -f name one file" should {
      "name the file" in {
        ScalatestCommandException.DuplicateOutputFile(jsonPath).message shouldBe s"scalatest/test: duplicate output file $jsonPath"
      }
    }

    "a test argument is unexpected" should {
      "name the argument" in {
        ScalatestCommandException.UnexpectedTestArgument("-oD").message shouldBe "scalatest/test: invalid ScalaTest argument -oD"
      }
    }

    "a test argument is invalid" should {
      "name the flag, the values given with it and the reason" in {
        ScalatestCommandException.InvalidTestArgument("-F", Seq("fast"), "it is not a number").message shouldBe
          "scalatest/test: ScalaTest argument -F, given fast rejected: it is not a number"
      }

      "name only the flag and the reason, where no value is given" in {
        ScalatestCommandException.InvalidTestArgument("-n", Nil, "Missing tag argument").message shouldBe
          "scalatest/test: ScalaTest argument -n rejected: Missing tag argument"
      }
    }

    "no module selector is given" should {
      "say one or more are required" in {
        ScalatestCommandException.NoModuleSelector.message shouldBe "scalatest/test: one or more module selectors required"
      }
    }

    "no output is given" should {
      "say no output is specified" in {
        ScalatestCommandException.NoOutput.message shouldBe "scalatest/test: no output specified"
      }
    }

    "a module selector resolves to no module" should {
      "name the selector and Mill's error" in {
        ScalatestCommandException
          .ModuleSelectorsWithNoTestModule(Seq(ModuleSelectorFailure.Unresolved(ModuleSelectorArgument("missing"), "Cannot resolve missing")))
          .message shouldBe "scalatest/test: failed to resolve missing: Cannot resolve missing"
      }
    }

    "several module selectors resolve to no test module" should {
      "name each selector, on its own line, in the order given" in {
        ScalatestCommandException
          .ModuleSelectorsWithNoTestModule(
            Seq(
              ModuleSelectorFailure.NoTestModule(ModuleSelectorArgument("util")),
              ModuleSelectorFailure.Unresolved(ModuleSelectorArgument("missing"), "Cannot resolve missing"),
              ModuleSelectorFailure.NoTestModule(ModuleSelectorArgument("core"))
            )
          )
          .message shouldBe lines(
          "scalatest/test: util does not resolve to a test module",
          "scalatest/test: failed to resolve missing: Cannot resolve missing",
          "scalatest/test: core does not resolve to a test module"
        )
      }
    }

    "no tests matched in any selected module" should {
      "give the filter arguments as they are written" in {
        ScalatestCommandException.NoTestsMatched(Seq("-w", "samples", "-z", "adds")).message shouldBe
          "scalatest/test: no tests matched -w samples -z adds in any selected module"
      }
    }

    "scalatest/test cannot run selected test modules" should {
      "name each module, on its own line, with why scalatest/test cannot run it, and nothing after them" in {
        val upstreamScalaTest = ResolvedDependency(Organization("org.scalatest"), ArtifactName("scalatest-core_3"), LibraryVersion("3.2.19"))
        ScalatestCommandException
          .NotTestModules(
            Seq(
              NotTestModuleReason.NotJvm(ModuleName("js.test")),
              NotTestModuleReason.InvalidScalaTestVersion(ModuleName("munit.test"), None),
              NotTestModuleReason.InvalidScalaTestVersion(ModuleName("upstream.test"), Some(upstreamScalaTest)),
              NotTestModuleReason.UnrecognisedArgument(ModuleName("args.test"), "--not-a-scalatest-argument"),
              NotTestModuleReason.InvalidArgument(ModuleName("scale.test"), "-F", "-F must be followed by a number, but 'fast' is not a number.")
            ),
            Seq.empty
          )
          .message shouldBe lines(
          "scalatest/test: selected test modules not run:",
          "  js.test: Scala.js and Native tests not implemented",
          s"  munit.test must depend on com.edc::scalatest::${ConsolidatedTestResultState.scalaTestVersion}",
          "  scalatest and scalatest-mill must be the same version: " +
            s"scalatest-mill depends on com.edc::scalatest::${ConsolidatedTestResultState.scalaTestVersion} but upstream.test depends on org.scalatest::scalatest::3.2.19",
          "  args.test: unrecognised testArgsDefault --not-a-scalatest-argument",
          "  scale.test: rejected testArgsDefault -F: -F must be followed by a number, but 'fast' is not a number."
        )
      }

      "also name, after them, each module whose tests cannot start, with each line of its failure beneath it" in {
        ScalatestCommandException
          .NotTestModules(
            Seq(NotTestModuleReason.NotJvm(ModuleName("js.test"))),
            Seq(
              ModuleStartFailure(ModuleName("broken.test"), "Resolution failed for 1 modules:\n  com.example:absent_3:0.0.1 not found"),
              ModuleStartFailure(ModuleName("unread.test"), "unread.test.testArgsDefault testArgsDefault fails")
            )
          )
          .message shouldBe lines(
          "scalatest/test: selected test modules not run:",
          "  js.test: Scala.js and Native tests not implemented",
          "scalatest/test: selected test modules cannot start:",
          "  broken.test:",
          "    Resolution failed for 1 modules:",
          "      com.example:absent_3:0.0.1 not found",
          "  unread.test:",
          "    unread.test.testArgsDefault testArgsDefault fails"
        )
      }
    }

    "the tests of selected modules failed" should {
      "name the one module that failed" in {
        ScalatestCommandException.ConsolidationFailed(rootFailed = false, Seq(ModuleName("broken.test")), Nil).message shouldBe
          "scalatest/test: The tests of broken.test failed"
      }

      "name each module that failed" in {
        ScalatestCommandException
          .ConsolidationFailed(rootFailed = false, Seq(ModuleName("alpha.test"), ModuleName("broken.test"), ModuleName("core.test")), Nil)
          .message shouldBe "scalatest/test: The tests of alpha.test, broken.test and core.test failed"
      }
    }

    "the root failed" should {
      "name the root, where no module failed" in {
        ScalatestCommandException.ConsolidationFailed(rootFailed = true, Nil, Nil).message shouldBe "scalatest/test: The root failed"
      }

      "name the root before each module that failed" in {
        ScalatestCommandException.ConsolidationFailed(rootFailed = true, Seq(ModuleName("alpha.test"), ModuleName("broken.test")), Nil).message shouldBe
          "scalatest/test: The root and the tests of alpha.test and broken.test failed"
      }
    }

    "an output file's path is a folder" should {
      "name the path" in {
        ScalatestCommandException.OutputPathIsDirectory(jsonPath).message shouldBe s"scalatest/test: cannot delete $jsonPath: it is a folder"
      }
    }

    "a parent folder of an output file's path is a file" should {
      "name the path and the file in the way" in {
        ScalatestCommandException.OutputPathParentIsFile(jsonPath, os.pwd / "out").message shouldBe
          s"scalatest/test: cannot write $jsonPath: ${ os.pwd / "out" } is a file"
      }
    }

    "output files are not written" should {
      "name each path and cause on its own line, and why a partly written file was not deleted" in {
        val textPath = os.pwd / "out" / "tests.txt"
        ScalatestCommandException
          .ConsolidationFailed(
            rootFailed = false,
            modules = Nil,
            unwrittenFiles = Seq(
              OutputFileFailure(jsonPath, new IOException("disk full"), deleteFailure = None),
              OutputFileFailure(textPath, new IOException("disk full"), deleteFailure = Some(new IOException("locked")))
            )
          )
          .message shouldBe lines(
          s"scalatest/test: cannot write $jsonPath: java.io.IOException: disk full",
          s"scalatest/test: cannot write $textPath: java.io.IOException: disk full; cannot delete the partly written file: java.io.IOException: locked"
        )
      }

      "name first, on a line of their own, the modules that failed" in {
        ScalatestCommandException
          .ConsolidationFailed(
            rootFailed = false,
            modules = Seq(ModuleName("alpha.test")),
            unwrittenFiles = Seq(OutputFileFailure(jsonPath, new IOException("disk full"), deleteFailure = None))
          )
          .message shouldBe lines(
          "scalatest/test: The tests of alpha.test failed",
          s"scalatest/test: cannot write $jsonPath: java.io.IOException: disk full"
        )
      }
    }

    "an output file is not deleted" should {
      "name the path and the cause" in {
        ScalatestCommandException.OutputFileNotDeleted(jsonPath, new IOException("locked")).message shouldBe
          s"scalatest/test: cannot delete $jsonPath: java.io.IOException: locked"
      }
    }

    "an output file is not created" should {
      "name the path and the cause" in {
        ScalatestCommandException.OutputFileNotCreated(jsonPath, new IOException("access denied")).message shouldBe
          s"scalatest/test: cannot create $jsonPath: java.io.IOException: access denied"
      }
    }
  }
}
