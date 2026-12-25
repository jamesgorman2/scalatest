package org.scalatest.mill.arguments

import org.scalatest.arguments.Arguments
import org.scalatest.arguments.ConfigMapEntryArgument
import org.scalatest.arguments.ParallelRunArgument
import org.scalatest.arguments.ParallelRunArgument.ThreadCount
import org.scalatest.matchers.should
import org.scalatest.mill.ParsedScalaTestArguments.ofScalatestCommand
import org.scalatest.mill.Scalatest.Consolidation
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.arguments.TestArguments.{mergeWith, testAndSuiteFilterArgs}
import org.scalatest.wordspec.AnyWordSpec

final class TestArgumentsSpec extends AnyWordSpec with should.Matchers {

  private def merged(moduleArguments: Seq[String], testArguments: Seq[String]): Seq[String] =
    ofScalatestCommand(testArguments*).mergeWith(ofScalatestCommand(moduleArguments*)).args

  private def validatedThreadCount(threadCount: Int): Either[ScalatestCommandException, Unit] =
    TestArguments.validate(Arguments.Parsed(parallelRunArgument = Some(ParallelRunArgument(sortsSuites = false, ThreadCount.Fixed(threadCount)))))

  private def validatedConfigMap(entries: (String, String)*): Either[ScalatestCommandException, Unit] =
    TestArguments.validate(Arguments.Parsed(configMapEntryArgument = Some(ConfigMapEntryArgument(entries.toMap))))

  private def validated(argumentValue: Consolidation.Arguments): Either[ScalatestCommandException, Unit] = {
    val (_, testArguments) = argumentValue.argumentsResolvedWith(os.pwd / "out" / "smokeTests")
    TestArguments.validate(testArguments)
  }

  "Test arguments merged with a module's own" when {
    for (
      (moduleArgument, testArgument, mergedArguments) <- Seq(
        (Seq("-P4"), Seq("-P2"), Seq("-P2", "-z", "adds", "-l", "samples.Slow")),
        (Seq("-F", "2"), Seq("-F", "3"), Seq("-F", "3.0", "-z", "adds", "-l", "samples.Slow")),
        (Seq("-T", "10"), Seq("-T", "20"), Seq("-z", "adds", "-l", "samples.Slow", "-T", "20.0")),
        (Seq("-S", "42"), Seq("-S", "7"), Seq("-S", "7", "-z", "adds", "-l", "samples.Slow")),
        (Seq("-W", "60", "30"), Seq("-W", "120", "60"), Seq("-W", "120", "60", "-z", "adds", "-l", "samples.Slow")),
        (Seq("-n", "samples.Db"), Seq("-n", "samples.Fast"), Seq("-z", "adds", "-l", "samples.Slow", "-n", "samples.Fast"))
      )
    ) {
      s"the module gives ${moduleArgument.mkString(" ")} and scalatest/test gives ${testArgument.mkString(" ")}" should {
        s"hold ${testArgument.mkString(" ")}, not the module's ${moduleArgument.mkString(" ")}, and every other argument" in {
          merged(Seq("-l", "samples.Slow") ++ moduleArgument, Seq("-z", "adds") ++ testArgument) shouldBe mergedArguments
        }
      }
    }

    "the module gives -P with a thread count and scalatest/test gives a -P alone before another with a thread count" should {
      "hold one -P, with the thread count scalatest/test gives" in {
        merged(Seq("-P4"), Seq("-P", "-P2")) shouldBe Seq("-P2")
      }
    }

    "each gives -D entries" should {
      "hold every key, with the value scalatest/test gives where both give one" in {
        merged(Seq("-Dcolour=red", "-Dsize=large"), Seq("-Dcolour=blue")) shouldBe Seq("-Dcolour=blue", "-Dsize=large")
      }
    }

    "each gives an -l" should {
      "exclude the tags of both" in {
        merged(Seq("-l", "samples.Slow"), Seq("-l", "samples.Db")) shouldBe Seq("-l", "samples.Slow", "-l", "samples.Db")
      }
    }

    "the module gives a -t and scalatest/test gives a -z" should {
      "hold only the -z" in {
        merged(Seq("-t", "adds"), Seq("-z", "pushes")) shouldBe Seq("-z", "pushes")
      }
    }

    "the module gives a -s with a -t after it and scalatest/test gives another -s" should {
      "drop the module's -s and its -t" in {
        merged(Seq("-s", "samples.Alpha", "-t", "pushes"), Seq("-s", "samples.Beta")) shouldBe Seq("-s", "samples.Beta")
      }
    }

    "the module gives a -z before its -s and scalatest/test gives another -s" should {
      "keep the module's -z" in {
        merged(Seq("-z", "adds", "-s", "samples.Alpha"), Seq("-s", "samples.Beta")) shouldBe Seq("-z", "adds", "-s", "samples.Beta")
      }
    }

    "the module gives a -s with a -t after it and scalatest/test gives only a -t" should {
      "keep the module's -s without its -t" in {
        merged(Seq("-s", "samples.Alpha", "-t", "pushes", "-s", "samples.Beta"), Seq("-t", "pops")) shouldBe
          Seq("-t", "pops", "-s", "samples.Alpha", "-s", "samples.Beta")
      }
    }

    "the module gives a -z before any -s and scalatest/test gives a -t after its -s" should {
      "drop the module's -z" in {
        merged(Seq("-z", "adds"), Seq("-s", "samples.Beta", "-t", "pops")) shouldBe Seq("-s", "samples.Beta", "-t", "pops")
      }
    }

    "the module gives a -s with a -t after it and scalatest/test gives neither a suite matcher nor a test matcher" should {
      "keep the module's -t after its -s" in {
        merged(Seq("-s", "samples.Alpha", "-t", "pushes", "-s", "samples.Beta"), Seq("-P2")) shouldBe
          Seq("-P2", "-s", "samples.Alpha", "-t", "pushes", "-s", "samples.Beta")
      }
    }

    "the module gives flags that scalatest/test does not give" should {
      "keep every one of them" in {
        merged(
          Seq("-P4", "-F", "2", "-T", "10", "-S", "42", "-W", "60", "30", "-n", "samples.Db"),
          Seq("-z", "adds")
        ) shouldBe Seq("-P4", "-S", "42", "-W", "60", "30", "-F", "2.0", "-z", "adds", "-n", "samples.Db", "-T", "10.0")
      }
    }

    "neither gives any argument" should {
      "be empty" in {
        merged(Nil, Nil) shouldBe empty
      }
    }
  }

  "The filter arguments of test arguments" should {
    for (
      arguments <- Seq(
        Seq("-w", "samples"),
        Seq("-m", "samples"),
        Seq("-s", "samples.Alpha"),
        Seq("-t", "adds two numbers"),
        Seq("-z", "adds"),
        Seq("-n", "samples.Fast"),
        Seq("-l", "samples.Slow")
      )
    ) {
      s"contain ${arguments.head}" in {
        ofScalatestCommand(arguments*).testAndSuiteFilterArgs shouldBe arguments
      }
    }

    "give suite matchers before the arguments that match tests" in {
      ofScalatestCommand("-z", "adds", "-w", "samples").testAndSuiteFilterArgs shouldBe Seq("-w", "samples", "-z", "adds")
    }

    "leave out every other argument" in {
      ofScalatestCommand("-Dcolour=blue", "-P4", "-F", "2", "-T", "10", "-S", "42", "-W", "60", "30").testAndSuiteFilterArgs shouldBe empty
    }
  }

  "Validating test arguments that were not parsed" should {
    "accept a thread count of 1" in {
      validatedThreadCount(1) shouldBe Right(())
    }

    "reject a thread count of 0, naming the flag and the thread count" in {
      validatedThreadCount(0) should matchPattern {
        case Left(ScalatestCommandException.InvalidTestArgument("-P", Seq("0"), _)) =>
      }
    }

    "accept an ordinary value from every method of the argument value that sets a test argument" in {
      validated(
        Consolidation
          .select("core.test")
          .D("colour" -> "blue")
          .n("samples.Fast")
          .l("samples.Slow")
          .P(4)
          .m("samples.ledger")
          .w("samples.reports")
          .t("reads the ledger")
          .z("ledger")
          .s("samples.LedgerSpec")
          .t("writes the ledger")
          .z("writes")
          .F(1.5)
          .T(2.5)
          .S(-42)
          .W(60, 30)
      ) shouldBe Right(())
    }

    "reject a value that the parser rejects, naming the flag" in {
      validated(Consolidation.select("core.test").n("")) should matchPattern {
        case Left(ScalatestCommandException.InvalidTestArgument("-n", _, _)) =>
      }
      validated(Consolidation.select("core.test").w("-x")) should matchPattern {
        case Left(ScalatestCommandException.InvalidTestArgument("-w", _, _)) =>
      }
    }

    "accept -D entries that each have a key and a value" in {
      validatedConfigMap("colour" -> "blue", "size" -> "large") shouldBe Right(())
    }

    "reject a -D entry with an empty key or an empty value, as the parser does" in {
      for (entry <- Seq("" -> "blue", "colour" -> "")) {
        validatedConfigMap("size" -> "large", entry) should matchPattern {
          case Left(ScalatestCommandException.InvalidTestArgument("-D", _, _)) =>
        }
      }
    }
  }
}
