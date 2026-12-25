package org.scalatest.mill.arguments

import org.scalatest.matchers.should
import org.scalatest.mill.ParsedScalaTestArguments.ofScalatestCommand
import org.scalatest.wordspec.AnyWordSpec

final class RunArgumentsSpec extends AnyWordSpec with should.Matchers {

  private def runArguments(moduleArguments: Seq[String], testArguments: Seq[String]): RunArguments =
    RunArguments.from(ofScalatestCommand(moduleArguments*), ofScalatestCommand(testArguments*))

  "A run's arguments" when {
    "the module and scalatest/test each give arguments" should {
      "hold the arguments of both, merged" in {
        runArguments(Seq("-Dcolour=red", "-S", "42"), Seq("-Dcolour=blue", "-z", "adds")).commandLine shouldBe
          Seq("-Dcolour=blue", "-S", "42", "-z", "adds")
      }
    }

    "neither gives any argument" should {
      "be empty" in {
        runArguments(Nil, Nil).commandLine shouldBe empty
      }
    }

    "scalatest/test gives suite matchers" should {
      val arguments = runArguments(Seq("-w", "other"), Seq("-w", "samples", "-m", "samples.ledger", "-t", "pushes", "-s", "samples.Alpha", "-n", "samples.Fast"))

      "leave the suite matchers out of the command line, and keep every other argument" in {
        arguments.commandLine shouldBe Seq("-t", "pushes", "-n", "samples.Fast")
      }

      "choose the test classes by them" in {
        arguments.suiteMatchers shouldBe
          SuiteMatchers(
            Seq(SuiteMatcher.Wildcard("samples"), SuiteMatcher.MembersOnly("samples.ledger"), SuiteMatcher.Suite("samples.Alpha", TestMatchers.none))
          )
      }
    }

    "scalatest/test gives a -t after the first of two -s" should {
      "give the -t to the first suite only" in {
        runArguments(Nil, Seq("-s", "samples.Alpha", "-t", "pushes", "-s", "samples.Beta")).commandLine shouldBe
          Seq("--suite-test", "samples.Alpha", "-t", "pushes")
      }
    }

    "scalatest/test gives a -z before its -s and a -t after it" should {
      "give the -z to every suite and the -t to the one suite" in {
        runArguments(Nil, Seq("-z", "adds", "-s", "samples.Alpha", "-t", "pushes")).commandLine shouldBe
          Seq("-z", "adds", "--suite-test", "samples.Alpha", "-t", "pushes")
      }
    }

    "the module gives suite matchers, with a -t and a -z after its -s" when {
      val moduleArguments = Seq("-w", "samples.ledger", "-m", "other", "-s", "samples.Alpha", "-t", "pushes", "-z", "adds")

      "scalatest/test gives no suite matcher" should {
        val arguments = runArguments(moduleArguments, Seq("-n", "samples.Fast"))

        "choose the test classes by the module's suite matchers" in {
          arguments.suiteMatchers shouldBe
            SuiteMatchers(
              Seq(
                SuiteMatcher.Wildcard("samples.ledger"),
                SuiteMatcher.MembersOnly("other"),
                SuiteMatcher.Suite("samples.Alpha", TestMatchers(Seq(TestMatcher.Name("pushes"), TestMatcher.NameSubstring("adds"))))
              )
            )
        }

        "give the module's -t and -z to the suite of its -s" in {
          arguments.commandLine shouldBe
            Seq("--suite-test", "samples.Alpha", "-t", "pushes", "--suite-test", "samples.Alpha", "-z", "adds", "-n", "samples.Fast")
        }
      }

      for (
        (testArguments, suiteMatcher) <- Seq(
          (Seq("-s", "samples.Beta"), SuiteMatcher.Suite("samples.Beta", TestMatchers.none)),
          (Seq("-w", "samples.reports"), SuiteMatcher.Wildcard("samples.reports")),
          (Seq("-m", "samples.reports"), SuiteMatcher.MembersOnly("samples.reports"))
        )
      ) {
        s"scalatest/test gives ${testArguments.mkString(" ")}" should {
          val arguments = runArguments(moduleArguments, testArguments)

          "choose the test classes only by it" in {
            arguments.suiteMatchers shouldBe SuiteMatchers(Seq(suiteMatcher))
          }

          "drop the module's -t and -z" in {
            arguments.commandLine shouldBe empty
          }
        }
      }
    }

    "scalatest/test gives an argument that filters which tests run" should {
      "not have to return tests" in {
        runArguments(Nil, Seq("-P4", "-n", "samples.Fast")).mustReturnTests shouldBe false
      }
    }

    "only the module gives an argument that filters which tests run" should {
      val arguments = runArguments(Seq("-n", "samples.Fast", "-P4"), Seq("-Dcolour=blue"))

      "have to return tests" in {
        arguments.mustReturnTests shouldBe true
      }

      "name the module's filter arguments" in {
        arguments.moduleTestAndSuiteFilterArgs shouldBe Seq("-n", "samples.Fast")
      }
    }
  }
}
