package org.scalatest.mill

import java.io.File
import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutputArgumentsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with StackSuiteSteps {

  private final case class OutputArgumentNotTaken(arguments: Seq[String], argument: String)

  Feature("Output arguments") {

    Scenario("With a bare -o, stdout holds no consolidated output") {
      Given("core.test holds CalculatorSuite, whose test adds two numbers writes dividing now to stdout")
      val invocation = whenInvokedWith("-o")

      stdoutShouldHoldNoConsolidatedOutput(Then, invocation)
    }

    val outputArgumentsNotTaken = Seq(
      OutputArgumentNotTaken(Seq("-oJ"), "-oJ"),
      OutputArgumentNotTaken(Seq("-oD"), "-oD"),
      OutputArgumentNotTaken(Seq("-oHz"), "-oHz"),
      OutputArgumentNotTaken(Seq("-fJH", "tests.txt"), "-fJH"),
      OutputArgumentNotTaken(Seq("-fHC", "tests.txt"), "-fHC"),
      OutputArgumentNotTaken(Seq("-fw", "tests.txt"), "-fw")
    )

    for (notTaken <- outputArgumentsNotTaken) {
      Scenario(s"The output argument ${notTaken.argument} fails the test command before any test starts") {
        givenTheBackground()
        val invocation = whenInvokedWith(notTaken.arguments*)

        theTestCommandShouldFail(Then, invocation, s"naming ${notTaken.argument}", s"was given: ${notTaken.argument}")
        neitherTestShouldHaveRun(And, invocation)
        stdoutShouldHoldNoConsolidatedOutput(And, invocation)
      }
    }

    Scenario("-oHP writes the human-readable output to stdout") {
      givenTheBackground()
      val invocation = whenInvokedWith("-oHP")

      stdoutShouldHoldTheHumanReadableOutput(Then, invocation)
    }

    val fileArgumentsHoldingHAndP = Seq("-fHP", "-fPH")

    for (argument <- fileArgumentsHoldingHAndP) {
      Scenario(s"-o $argument tests.txt writes the human-readable output to the file tests.txt") {
        givenTheBackground()
        val invocation = whenInvokedWith("-o", argument, "tests.txt")

        theFileShouldHoldTheHumanReadableOutput(Then, invocation, "tests.txt")
      }
    }

    val outputArgumentsHoldingOnlyP = Seq(Seq("-oP"), Seq("-fP", "tests.txt"))

    for (arguments <- outputArgumentsHoldingOnlyP) {
      Scenario(s"The tests run under ${arguments.mkString(" ")}") {
        givenTheBackground()
        val invocation = whenInvokedWith(arguments*)

        theTestPushesShouldHaveRun(Then, invocation)
      }
    }

    val ordersAndRepeatsOfFHwc = Seq("-fHcw", "-fcwH", "-fHHwwcc")

    for (variant <- ordersAndRepeatsOfFHwc) {
      Scenario(s"$variant writes the output that -fHwc writes") {
        givenTheBackground()
        val invocation = whenInvokedWith("-fHwc", "tests.txt", variant, "other.txt")

        theFileShouldHoldTheSameHumanReadableOutputAs(Then, invocation, "other.txt", "tests.txt")
      }
    }

    val charactersOnAnOWithNoOutputLetter = Seq("w", "c")

    for (character <- charactersOnAnOWithNoOutputLetter) {
      Scenario(s"-o$character writes no consolidated output to stdout") {
        givenTheBackground()
        val invocation = whenInvokedWith(s"-o$character")

        stdoutShouldHoldNoConsolidatedOutput(Then, invocation)
      }
    }

    val twoOutputFilesNamingOneFile = Seq(
      Seq("-fH", "tests.txt", "-fH", "tests.txt"),
      Seq("-fH", "tests.txt", "-fJ", "tests.txt"),
      Seq("-fH", "tests.txt", "-fJ", "reports/../tests.txt")
    )

    for (arguments <- twoOutputFilesNamingOneFile) {
      Scenario(s"Two -f arguments that name one file fail the test command, naming the file: ${arguments.mkString(" ")}") {
        givenTheBackground()
        val invocation = whenInvokedWith(arguments*)

        theTestCommandShouldFail(Then, invocation, "naming tests.txt", "both name ", s"${File.separator}tests.txt")
        neitherTestShouldHaveRun(And, invocation)
        stdoutShouldHoldNoConsolidatedOutput(And, invocation)
      }
    }
  }
}
