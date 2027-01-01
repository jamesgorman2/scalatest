package org.scalatest.mill

import java.nio.file.InvalidPathException
import java.nio.file.Path
import org.scalatest.arguments.Arguments as TestArguments
import org.scalatest.consolidation.OutputFilter
import org.scalatest.consolidation.OutputFormatting
import org.scalatest.matchers.should
import org.scalatest.mill.Scalatest.Consolidation
import org.scalatest.mill.Scalatest.Consolidation.Arguments
import org.scalatest.mill.Scalatest.Consolidation.H
import org.scalatest.mill.Scalatest.Consolidation.J
import org.scalatest.mill.Scalatest.Consolidation.P
import org.scalatest.mill.arguments.ConsoleOutputArgument
import org.scalatest.mill.arguments.ConsolidationArguments
import org.scalatest.mill.arguments.ConsolidationReporterArgument
import org.scalatest.mill.arguments.ConsolidationReporterArgument.HumanReadable
import org.scalatest.mill.arguments.ConsolidationReporterArgument.Json
import org.scalatest.mill.arguments.ConsolidationReporterArgument.Noop
import org.scalatest.mill.arguments.ConsolidationReporterArgument.Progress
import org.scalatest.mill.arguments.ConsolidationReporterArgument.ProgressAndHumanReadable
import org.scalatest.mill.arguments.FileOutputArgument
import org.scalatest.mill.arguments.ModuleSelectorArgument
import org.scalatest.wordspec.AnyWordSpec

final class ArgumentValueSpec extends AnyWordSpec with should.Matchers {

  private val consolidatedTestFolder: os.Path = os.pwd / "out" / "smokeTests"

  private val coreTest: Arguments = Consolidation.select("core.test")

  private val withoutColour: Set[OutputFormatting] = Set(OutputFormatting.WithoutColour)

  private val terse: Set[OutputFormatting] = Set(OutputFormatting.Terse)

  private val withoutColourWithDurations: Set[OutputFormatting] = Set(OutputFormatting.WithoutColour, OutputFormatting.Durations)

  private val everyFilter: Set[OutputFilter] = OutputFilter.values.toSet

  private def resolved(argumentValue: Arguments): (ConsolidationArguments, TestArguments.Parsed) =
    argumentValue.argumentsResolvedWith(consolidatedTestFolder)

  private def consolidationArguments(argumentValue: Arguments): ConsolidationArguments = {
    val (consolidationArguments, _) = resolved(argumentValue)
    consolidationArguments
  }

  private def moduleSelectors(argumentValue: Arguments): Seq[ModuleSelectorArgument] = consolidationArguments(argumentValue).moduleSelectorArguments

  private def consoleReporter(argumentValue: Arguments): Option[ConsolidationReporterArgument] =
    consolidationArguments(argumentValue).consoleOutputArgument.map(_.reporter)

  private def fileReporters(argumentValue: Arguments): Seq[(ConsolidationReporterArgument, os.FilePath)] =
    consolidationArguments(argumentValue).fileOutputArgument.toSeq.flatMap(_.reporters)

  private def testArguments(argumentValue: Arguments): Seq[String] = {
    val (_, testArguments) = resolved(argumentValue)
    testArguments.args
  }

  private def withNestedClasses(declaring: Class[?]): Seq[Class[?]] = declaring +: declaring.getDeclaredClasses.toSeq.flatMap(withNestedClasses)

  "An argument value" when {
    "given module selectors as strings" should {
      "hold each as given, in call order, whatever it resolves to" in {
        moduleSelectors(Consolidation.select("core.test", "nothing.it").select("__.it", "util.test")) shouldBe
          Seq("core.test", "nothing.it", "__.it", "util.test").map(ModuleSelectorArgument(_))
      }
    }

    "given only a module selector" should {
      "set no output argument and no test argument" in {
        resolved(coreTest) shouldBe ((ConsolidationArguments(moduleSelectorArguments = Seq(ModuleSelectorArgument("core.test"))), TestArguments.Parsed()))
      }
    }

    "given .o" should {
      "write nothing to the console where given nothing" in {
        consoleReporter(coreTest.o()) shouldBe Some(Noop)
      }

      "write to the console with each reporter it takes" in {
        consoleReporter(coreTest.o(H)) shouldBe Some(HumanReadable(Set.empty, Set.empty))
        consoleReporter(coreTest.o(P)) shouldBe Some(Progress(Set.empty))
        consoleReporter(coreTest.o(H.P)) shouldBe Some(ProgressAndHumanReadable(Set.empty, Set.empty))
      }

      "fail as a second one is called, through either name" in {
        intercept[ScalatestCommandException](coreTest.o(P).stdoutReporter(H.P)) shouldBe ScalatestCommandException.DuplicateConsoleOutput
        intercept[ScalatestCommandException](coreTest.stdoutReporter(P).o()) shouldBe ScalatestCommandException.DuplicateConsoleOutput
        intercept[ScalatestCommandException](coreTest.o().stdoutReporter()) shouldBe ScalatestCommandException.DuplicateConsoleOutput
        intercept[ScalatestCommandException](coreTest.stdoutReporter().o(H.w)) shouldBe ScalatestCommandException.DuplicateConsoleOutput
      }
    }

    "given a reporter with options" should {
      "hold every option that H takes" in {
        consoleReporter(coreTest.o(H.w.d.c.x.e.o.m.r)) shouldBe Some(HumanReadable(withoutColourWithDurations, everyFilter))
      }

      "hold every option that P takes on the console" in {
        consoleReporter(coreTest.o(P.w)) shouldBe Some(Progress(withoutColour))
      }

      "hold every option that P takes in a file" in {
        fileReporters(coreTest.f(P.t.w, "dots.txt")) shouldBe Seq((Progress(terse ++ withoutColour), os.sub / "dots.txt"))
      }

      "hold every option that J takes" in {
        fileReporters(coreTest.f(J.c.x.e.o.m.r, "tests.json")) shouldBe Seq((Json(everyFilter), os.sub / "tests.json"))
      }

      "hold every option that H with P takes on the console" in {
        consoleReporter(coreTest.o(H.P.w.d.c.x.e.o.m.r)) shouldBe Some(ProgressAndHumanReadable(withoutColourWithDurations, everyFilter))
      }

      "hold every option that H with P takes in a file" in {
        fileReporters(coreTest.f(H.P.t.w.d.c.x.e.o.m.r, "both.txt")) shouldBe
          Seq((ProgressAndHumanReadable(OutputFormatting.values.toSet, everyFilter), os.sub / "both.txt"))
      }

      "keep the options given before t" in {
        fileReporters(coreTest.f(P.w.t, "dots.txt").f(H.P.w.c.t, "both.txt")) shouldBe Seq(
          (Progress(withoutColour ++ terse), os.sub / "dots.txt"),
          (ProgressAndHumanReadable(withoutColour ++ terse, Set(OutputFilter.SucceededTests)), os.sub / "both.txt")
        )
      }

      "write an option given twice once" in {
        H.c.w.c.toString shouldBe "Hwc"
        P.t.w.t.toString shouldBe "Ptw"
        H.P.t.c.t.toString shouldBe "PHtc"
      }

      "give H with P from H.P and from P.H, keeping the options already given" in {
        consoleReporter(coreTest.o(H.w.P.d)) shouldBe Some(ProgressAndHumanReadable(withoutColourWithDurations, Set.empty))
        consoleReporter(coreTest.o(P.w.H.c)) shouldBe Some(ProgressAndHumanReadable(withoutColour, Set(OutputFilter.SucceededTests)))
        fileReporters(coreTest.f(P.w.t.H, "both.txt")) shouldBe Seq((ProgressAndHumanReadable(withoutColour ++ terse, Set.empty), os.sub / "both.txt"))
      }
    }

    "given .f with a path" should {
      "write to the path with the reporter, in call order, through either name" in {
        fileReporters(coreTest.f(H.w, "tests.txt").fileReporter("progress.txt", P).f(H.P, "both.txt")) shouldBe Seq(
          (HumanReadable(withoutColour, Set.empty), os.sub / "tests.txt"),
          (Progress(Set.empty), os.sub / "progress.txt"),
          (ProgressAndHumanReadable(Set.empty, Set.empty), os.sub / "both.txt")
        )
      }
    }

    "given .f with an invalid path" should {
      "fail as scalatest/test does, naming the path and why it is not valid" in {
        val invalidPath = "tests\u0000.json"
        val reason = intercept[InvalidPathException](Path.of(invalidPath)).getReason
        intercept[ScalatestCommandException](coreTest.f(J, invalidPath)) shouldBe
          ScalatestCommandException.OutputPathInvalid(invalidPath, reason)
      }

      "fail where an absolute path resolves above the filesystem root, naming the path" in {
        val aboveRoot = "/a/../../../tests.json"
        intercept[ScalatestCommandException](coreTest.f(J, aboveRoot)) shouldBe
          ScalatestCommandException.OutputPathInvalid(aboveRoot, "resolves above the filesystem root")
      }
    }

    "given .f without a path" should {
      "name consolidated.txt in the ConsolidatedTest module's folder for H with P" in {
        fileReporters(coreTest.f(H.P)) shouldBe Seq((ProgressAndHumanReadable(Set.empty, Set.empty), consolidatedTestFolder / "consolidated.txt"))
      }

      "name consolidated.txt in the ConsolidatedTest module's folder for H with P and t" in {
        fileReporters(coreTest.f(H.P.t)) shouldBe Seq((ProgressAndHumanReadable(terse, Set.empty), consolidatedTestFolder / "consolidated.txt"))
      }

      "add it through .fileReporter too" in {
        fileReporters(coreTest.fileReporter(H.P.w)) shouldBe
          Seq((ProgressAndHumanReadable(withoutColour, Set.empty), consolidatedTestFolder / "consolidated.txt"))
      }

      "add an -f for each call, even where they name the same file, leaving scalatest/test to fail on the duplicate" in {
        fileReporters(coreTest.f(J).f(J.c)) shouldBe Seq(
          (Json(Set.empty), consolidatedTestFolder / "consolidated.json"),
          (Json(Set(OutputFilter.SucceededTests)), consolidatedTestFolder / "consolidated.json")
        )
      }
    }

    "given -D entries" should {
      "hold one entry for each key, with its latest value, through either name" in {
        testArguments(coreTest.D("colour" -> "blue", "size" -> "large").config("shape" -> "round").D("colour" -> "red")) should contain theSameElementsAs
          Seq("-Dcolour=red", "-Dsize=large", "-Dshape=round")
      }

      "hold an entry with an empty key as given, leaving scalatest/test to fail on it" in {
        testArguments(coreTest.D("" -> "blue")) shouldBe Seq("-D=blue")
      }
    }

    "given test arguments that a later call adds to" should {
      "hold the values of each flag in call order, through either name" in {
        val argumentValue = coreTest
          .n("samples.Fast")
          .includeTags("samples.Db")
          .l("samples.Flaky")
          .excludeTags("samples.Manual")
          .m("samples.ledger")
          .membersOnly("samples.audit")
          .w("samples.reports")
          .wildcard("samples.export")
          .t("writes the ledger")
          .testName("reads the ledger")
          .z("ledger")
          .testNameSubstring("audit")
          .s("samples.LedgerSpec")
          .suite("samples.AuditSpec")
          .n("samples.Network")
        testArguments(argumentValue) shouldBe Seq(
          Seq("-m", "samples.ledger", "-m", "samples.audit"),
          Seq("-t", "writes the ledger", "-t", "reads the ledger", "-z", "ledger", "-z", "audit"),
          Seq("-s", "samples.LedgerSpec", "-s", "samples.AuditSpec"),
          Seq("-l", "samples.Flaky", "-l", "samples.Manual"),
          Seq("-n", "samples.Fast", "-n", "samples.Db", "-n", "samples.Network"),
          Seq("-w", "samples.reports", "-w", "samples.export")
        ).flatten
      }
    }

    "given .t and .z after one .s and before another" should {
      "put them after the first -s only" in {
        testArguments(coreTest.t("reads").s("samples.LedgerSpec").t("writes").z("adds").s("samples.AuditSpec")) shouldBe
          Seq("-t", "reads", "-s", "samples.LedgerSpec", "-t", "writes", "-z", "adds", "-s", "samples.AuditSpec")
      }
    }

    "given test arguments that a later call replaces" should {
      "hold only the latest -P, through either name" in {
        testArguments(coreTest.P(2).parallel(4)) shouldBe Seq("-P4")
        testArguments(coreTest.parallel(4).P(1)) shouldBe Seq("-P1")
      }

      "hold only the latest -F, through either name, as Scala writes the number" in {
        testArguments(coreTest.F(1.5).spanScaleFactor(2)) shouldBe Seq("-F", "2.0")
        testArguments(coreTest.spanScaleFactor(2).F(0.25)) shouldBe Seq("-F", "0.25")
      }

      "hold only the latest -T, through either name" in {
        testArguments(coreTest.T(1.5).testSortingTimeout(3)) shouldBe Seq("-T", "3.0")
        testArguments(coreTest.testSortingTimeout(3).T(0.5)) shouldBe Seq("-T", "0.5")
      }

      "hold only the latest -S, through either name" in {
        testArguments(coreTest.S(1).seed(9876543210L)) shouldBe Seq("-S", "9876543210")
        testArguments(coreTest.seed(1).S(-3)) shouldBe Seq("-S", "-3")
      }

      "hold only the latest -W, through either name" in {
        testArguments(coreTest.W(60, 30).slowpokeDetection(120, 15)) shouldBe Seq("-W", "120", "15")
        testArguments(coreTest.slowpokeDetection(120, 15).W(5, 1)) shouldBe Seq("-W", "5", "1")
      }
    }

    "given every kind of argument" should {
      "hold them all, whatever the call order" in {
        val argumentValue = Consolidation
          .select("core.test")
          .haltOnFailure
          .W(60, 30)
          .S(42)
          .T(2.5)
          .F(1.5)
          .z("ledger")
          .n("samples.Fast")
          .P(4)
          .D("colour" -> "blue")
          .w("samples.ledger")
          .f(J, "reports/tests.json")
          .o(H)
          .select("util.test")
        consolidationArguments(argumentValue) shouldBe ConsolidationArguments(
          consoleOutputArgument = Some(ConsoleOutputArgument(HumanReadable(Set.empty, Set.empty))),
          fileOutputArgument = Some(FileOutputArgument(Seq((Json(Set.empty), os.FilePath("reports/tests.json"))))),
          moduleSelectorArguments = Seq("core.test", "util.test").map(ModuleSelectorArgument(_)),
          haltOnFailure = true
        )
        testArguments(argumentValue) shouldBe Seq(
          "-Dcolour=blue", "-P4", "-S", "42", "-W", "60", "30", "-F", "1.5", "-z", "ledger", "-n", "samples.Fast", "-T", "2.5", "-w",
          "samples.ledger"
        )
      }
    }

    "a method is called on it" should {
      "leave it unchanged" in {
        val base = coreTest.f(H, "base.txt").n("samples.Fast")
        val before = resolved(base)
        Seq(
          base.select("util.test"),
          base.o(P),
          base.f(J),
          base.f(H, "tests.txt"),
          base.haltOnFailure,
          base.s("samples.Alpha"),
          base.D("colour" -> "blue"),
          base.n("samples.Db"),
          base.P(2),
          base.F(2),
          base.T(2),
          base.S(2),
          base.W(2, 1)
        ).foreach(resolved)
        resolved(base) shouldBe before
      }
    }
  }

  "The argument value's classes" should {
    "declare no method naming a class missing from the unit tests' run-time classpath" in {
      // Scala records the types nested in a top-level object as nested in its mirror class, not in its module class.
      val mirrorOfScalatest =
        Option(Consolidation.getClass.getDeclaringClass)
          .getOrElse(fail(s"${Consolidation.getClass.getName} does not have a declaring class"))
      val classes = Scalatest.getClass +: withNestedClasses(mirrorOfScalatest)
      require(classes.contains(classOf[Consolidation.HumanReadableAndProgress]), s"the walk reached only ${classes.map(_.getName)}")
      for (declaring <- classes) {
        noException should be thrownBy declaring.getDeclaredMethods
      }
    }
  }
}
