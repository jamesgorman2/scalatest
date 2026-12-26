package org.scalatest.tools

import org.scalatest.arguments.ArgumentParser
import org.scalatest.arguments.Arguments
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class FrameworkArgumentParserSpec extends AnyWordSpec with Matchers {

  private val graphicReporterNotSupported = "Graphic reporter -g is not supported when running ScalaTest from sbt."

  private val suiteSortingNotSupported =
    "-PS is not supported when running ScalaTest from sbt, please use sbt parallel and logBuffered configuration instead."

  private val threadCountRequired =
    "-P without specifying <numthreads> is not supported when running ScalaTest from sbt, please use sbt parallel configuration instead."

  private def rejection(arguments: String*): String =
    Framework.argumentParser.split(arguments) match {
      case Arguments.Invalid(_, _, message) => message
      case other => fail(s"${arguments.mkString(" ")} was not rejected: $other")
    }

  "The build tool runner's argument parser" when {

    "given the graphic reporter" should {
      "reject it as unsupported" in {
        rejection("-g") shouldBe graphicReporterNotSupported
        rejection("-gN") shouldBe graphicReporterNotSupported
      }

      "reject a configuration the runner does not accept before rejecting the graphic reporter" in {
        Framework.argumentParser.split(Seq("-gq")) shouldBe ArgumentParser.default.split(Seq("-gq"))
      }
    }

    "given the parallel run argument without a thread count" should {
      "reject it" in {
        for (argument <- Seq("-P", "-Pmany")) {
          rejection(argument) shouldBe threadCountRequired
        }
      }

      "accept it after a parallel run argument with a thread count" in {
        Framework.argumentParser.split(Seq("-P4", "-P")) shouldBe an[Arguments.Parsed]
      }

      "accept it before a parallel run argument with a thread count, taking that thread count" in {
        Framework.argumentParser.split(Seq("-P", "-P4")) shouldBe ArgumentParser.default.split(Seq("-P4"))
      }
    }

    "given the parallel run argument that sorts suites" should {
      "reject it, with or without a thread count" in {
        for (argument <- Seq("-PS", "-PS4", "-PSC")) {
          rejection(argument) shouldBe suiteSortingNotSupported
        }
      }

      "reject it after a parallel run argument without a thread count" in {
        rejection("-P", "-PS") shouldBe suiteSortingNotSupported
      }

      "accept it after a parallel run argument with a thread count" in {
        Framework.argumentParser.split(Seq("-P4", "-PS")) shouldBe an[Arguments.Parsed]
      }
    }

    "given the parallel run argument with a thread count or no bound" should {
      "accept it" in {
        for (argument <- Seq("-P4", "-PC")) {
          Framework.argumentParser.split(Seq(argument)) shouldBe an[Arguments.Parsed]
        }
      }
    }
  }

  "The build tool runner's unrestricted argument parser" when {

    "given each flag the build tool runner's argument parser rejects as unsupported" should {
      "accept it" in {
        val arguments = Seq(
          Seq("-s", "my.Spec", "-i", "1"),
          Seq("-R", "target/classes"),
          Seq("-A", "failed.txt"),
          Seq("-j", "my.JUnitSuite"),
          Seq("-b", "testng.xml"),
          Seq("-q", "Spec"),
          Seq("-Q"),
          Seq("-g"),
          Seq("-P"),
          Seq("-PS")
        )
        for (flagAndValues <- arguments) {
          Framework.unrestrictedArgumentParser.split(flagAndValues) shouldBe an[Arguments.Parsed]
        }
      }
    }

    "given a flag the build tool runner's argument parser accepts" should {
      "parse it as that parser does" in {
        val arguments = Seq("-oD", "-oZ", "-z", "-y", "-P4", "--test-event-log", "events.log")
        Framework.unrestrictedArgumentParser.split(arguments) shouldBe Framework.argumentParser.split(arguments)
      }
    }

    "given a flag the command-line runner rejects as deprecated" should {
      "return it as unrecognised" in {
        Framework.unrestrictedArgumentParser.split(Seq("-c")) shouldBe Arguments.Unrecognised("-c")
      }
    }

    "given a test of one suite" should {
      "return the flag as unrecognised" in {
        Framework.unrestrictedArgumentParser.split(Seq("--suite-test", "my.Spec", "-t", "a test")) shouldBe
          Arguments.Unrecognised("--suite-test")
      }
    }

    "told that the run halts on failure" should {
      "return the flag as unrecognised" in {
        Framework.unrestrictedArgumentParser.split(Seq("--worker-halt-on-failure")) shouldBe Arguments.Unrecognised("--worker-halt-on-failure")
      }
    }
  }
}
