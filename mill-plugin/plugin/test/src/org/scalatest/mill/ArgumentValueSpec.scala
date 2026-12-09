package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.matchers.should
import org.scalatest.mill.Scalatest.Consolidation
import org.scalatest.mill.Scalatest.Consolidation.Arguments
import org.scalatest.mill.Scalatest.Consolidation.H
import org.scalatest.mill.Scalatest.Consolidation.J
import org.scalatest.mill.Scalatest.Consolidation.P
import org.scalatest.wordspec.AnyWordSpec

final class ArgumentValueSpec extends AnyWordSpec with should.Matchers {

  private val consolidatedTestFolder: Path = NamedArgumentValue.consolidatedTestFolderOf(ArgumentValueName("smokeTests"))

  private val coreTest: Arguments = Consolidation.select("core.test")

  private def converted(argumentValue: Arguments): Seq[String] = argumentValue.forTestCommand(consolidatedTestFolder)

  private def convertedAfterTheSelector(argumentValue: Arguments): Seq[String] = converted(argumentValue).drop(1)

  private def frameworkArguments(argumentValue: Arguments): Seq[String] = {
    val arguments = converted(argumentValue)
    arguments.drop(arguments.lastIndexOf("--") + 1)
  }

  private def inConsolidatedTestFolder(file: String): String = consolidatedTestFolder.resolve(file).toString

  private def withNestedClasses(declaring: Class[?]): Seq[Class[?]] = declaring +: declaring.getDeclaredClasses.toSeq.flatMap(withNestedClasses)

  "An argument value" when {
    "given module selectors as strings" should {
      "hold each as given, in call order, whatever it resolves to" in {
        converted(Consolidation.select("core.test", "nothing.it").select("__.it", "util.test")) shouldBe
          Seq("core.test", "nothing.it", "__.it", "util.test")
      }
    }

    "given no .o" should {
      "set no -o" in {
        converted(coreTest) shouldBe Seq("core.test")
      }
    }

    "given .o" should {
      "set an -o with no output letter where given nothing" in {
        convertedAfterTheSelector(coreTest.o()) shouldBe Seq("-o")
      }

      "set an -o holding each set of output letters it takes" in {
        convertedAfterTheSelector(coreTest.o(P)) shouldBe Seq("-oP")
        convertedAfterTheSelector(coreTest.o(H.P)) shouldBe Seq("-oHP")
      }

      "replace an earlier .o, through either name" in {
        convertedAfterTheSelector(coreTest.o(P).stdoutReporter(H.P)) shouldBe Seq("-oHP")
        convertedAfterTheSelector(coreTest.stdoutReporter(P).o()) shouldBe Seq("-o")
        convertedAfterTheSelector(coreTest.o().stdoutReporter(H.w)) shouldBe Seq("-oHw")
        convertedAfterTheSelector(coreTest.o(P).stdoutReporter()) shouldBe Seq("-o")
      }
    }

    "given output letters followed by characters" should {
      "write every character that H takes after it" in {
        convertedAfterTheSelector(coreTest.o(H.w.d.c.x.e.o.m.r)) shouldBe Seq("-oHwdcxeomr")
      }

      "write every character that P takes after it" in {
        convertedAfterTheSelector(coreTest.o(P.w)) shouldBe Seq("-oPw")
      }

      "write every character that J takes after it" in {
        convertedAfterTheSelector(coreTest.f(J.c.x.e.o.m.r, "tests.json")) shouldBe Seq("-fJcxeomr", "tests.json")
      }

      "write every character that H with P takes after them" in {
        convertedAfterTheSelector(coreTest.o(H.P.w.d.c.x.e.o.m.r)) shouldBe Seq("-oHPwdcxeomr")
      }

      "write a character given twice once" in {
        convertedAfterTheSelector(coreTest.o(H.c.w.c)) shouldBe Seq("-oHcw")
      }

      "give H with P from H.P and from P.H, keeping the characters already given" in {
        convertedAfterTheSelector(coreTest.o(H.w.P.d)) shouldBe Seq("-oHPwd")
        convertedAfterTheSelector(coreTest.o(P.w.H.c)) shouldBe Seq("-oHPwc")
      }
    }

    "given .f with a path" should {
      "add an -f followed by the path, in call order, through either name" in {
        convertedAfterTheSelector(coreTest.f(H.w, "tests.txt").fileReporter("progress.txt", P).f(H.P, "both.txt")) shouldBe
          Seq("-fHw", "tests.txt", "-fP", "progress.txt", "-fHP", "both.txt")
      }
    }

    "given .f without a path" should {
      "name consolidated.txt in the ConsolidatedTest module's folder for H with P" in {
        convertedAfterTheSelector(coreTest.f(H.P)) shouldBe Seq("-fHP", inConsolidatedTestFolder("consolidated.txt"))
      }

      "add it through .fileReporter too" in {
        convertedAfterTheSelector(coreTest.fileReporter(H.P.w)) shouldBe Seq("-fHPw", inConsolidatedTestFolder("consolidated.txt"))
      }

      "add an -f for each call, even where they name the same file, leaving scalatest/test to refuse it" in {
        convertedAfterTheSelector(coreTest.f(J).f(J.c)) shouldBe
          Seq("-fJ", inConsolidatedTestFolder("consolidated.json"), "-fJc", inConsolidatedTestFolder("consolidated.json"))
      }
    }

    "given class globs" should {
      "add them after one --, in call order" in {
        convertedAfterTheSelector(coreTest.classes("samples.Alpha*", "samples.Beta1").classes("samples.Gamma*")) shouldBe
          Seq("--", "samples.Alpha*", "samples.Beta1", "samples.Gamma*")
      }
    }

    "given class globs and framework arguments" should {
      "write the class globs after the first -- and the framework arguments after the second" in {
        convertedAfterTheSelector(coreTest.classes("samples.Alpha*").z("fast")) shouldBe Seq("--", "samples.Alpha*", "--", "-z", "fast")
      }
    }

    "given -D entries" should {
      "hold one entry for each key, with its latest value, in the order each key was first given, through either name" in {
        frameworkArguments(coreTest.D("colour" -> "blue", "size" -> "large").config("shape" -> "round").D("colour" -> "red")) shouldBe
          Seq("-Dcolour=red", "-Dsize=large", "-Dshape=round")
      }

      "hold an entry with an empty key as given, leaving its refusal to scalatest/test" in {
        frameworkArguments(coreTest.D("" -> "blue")) shouldBe Seq("-D=blue")
      }
    }

    "given framework arguments that a later call adds to" should {
      "hold each flag and its value in call order, through either name" in {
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
          .n("samples.Network")
        frameworkArguments(argumentValue) shouldBe Seq(
          "-n", "samples.Fast", "-n", "samples.Db", "-l", "samples.Flaky", "-l", "samples.Manual", "-m", "samples.ledger", "-m",
          "samples.audit", "-w", "samples.reports", "-w", "samples.export", "-t", "writes the ledger", "-t", "reads the ledger",
          "-z", "ledger", "-z", "audit", "-n", "samples.Network"
        )
      }
    }

    "given framework arguments that a later call replaces" should {
      "hold only the latest -P, through either name" in {
        frameworkArguments(coreTest.P(2).parallel(4)) shouldBe Seq("-P4")
        frameworkArguments(coreTest.parallel(4).P(1)) shouldBe Seq("-P1")
      }

      "hold only the latest -F, through either name, as Scala writes the number" in {
        frameworkArguments(coreTest.F(1.5).spanScaleFactor(2)) shouldBe Seq("-F", "2.0")
        frameworkArguments(coreTest.spanScaleFactor(2).F(0.25)) shouldBe Seq("-F", "0.25")
      }

      "hold only the latest -T, through either name" in {
        frameworkArguments(coreTest.T(1.5).testSortingTimeout(3)) shouldBe Seq("-T", "3.0")
        frameworkArguments(coreTest.testSortingTimeout(3).T(0.5)) shouldBe Seq("-T", "0.5")
      }

      "hold only the latest -S, through either name" in {
        frameworkArguments(coreTest.S(1).seed(9876543210L)) shouldBe Seq("-S", "9876543210")
        frameworkArguments(coreTest.seed(1).S(-3)) shouldBe Seq("-S", "-3")
      }

      "hold only the latest -W, through either name" in {
        frameworkArguments(coreTest.W(60, 30).slowpokeDetection(120, 15)) shouldBe Seq("-W", "120", "15")
        frameworkArguments(coreTest.slowpokeDetection(120, 15).W(5, 1)) shouldBe Seq("-W", "5", "1")
      }
    }

    "given every kind of argument" should {
      "convert them in the order scalatest/test reads them" in {
        val argumentValue = Consolidation
          .select("core.test")
          .W(60, 30)
          .S(42)
          .T(2.5)
          .F(1.5)
          .z("ledger")
          .n("samples.Fast")
          .P(4)
          .D("colour" -> "blue")
          .classes("samples.Ledger*")
          .f(J, "reports/tests.json")
          .o(H)
          .select("util.test")
        converted(argumentValue) shouldBe Seq(
          "core.test", "util.test", "-oH", "-fJ", "reports/tests.json", "--", "samples.Ledger*", "--", "-Dcolour=blue", "-P4", "-z",
          "ledger", "-n", "samples.Fast", "-F", "1.5", "-T", "2.5", "-S", "42", "-W", "60", "30"
        )
      }
    }

    "a method is called on it" should {
      "leave it unchanged" in {
        val base = coreTest.o(H).n("samples.Fast")
        val before = converted(base)
        Seq(
          base.select("util.test"),
          base.o(P),
          base.f(J),
          base.f(H, "tests.txt"),
          base.classes("samples.Alpha*"),
          base.D("colour" -> "blue"),
          base.n("samples.Db"),
          base.P(2),
          base.F(2),
          base.T(2),
          base.S(2),
          base.W(2, 1)
        ).foreach(converted)
        converted(base) shouldBe before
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
