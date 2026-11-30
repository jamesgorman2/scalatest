package org.scalatest.mill

import java.io.File
import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutputArgumentsSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with BuildSteps
    with TestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private final case class OutputArgumentNotTaken(arguments: Seq[String], argument: String)

  Feature("Output arguments") {

    Scenario("With a bare -o, stdout holds no consolidated output") {
      val world = givenCoreTestHoldsCalculatorSuite()
      whenInvokedWith(world)("-o")

      stdoutShouldHoldNoConsolidatedOutput(Then, world)
      // A test command that failed before any test started would also hold no consolidated output on stdout.
      shouldHaveRun(world, "adds two numbers")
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
        val world = givenTheBackground()
        val result = whenInvokedWith(world)(notTaken.arguments*)

        theTestCommandShouldFail(Then, result, s"naming ${notTaken.argument}", s"was given: ${notTaken.argument}")
        neitherTestShouldHaveRun(And, world)
        stdoutShouldHoldNoConsolidatedOutput(And, world)
      }
    }

    Scenario("-oHP writes the human-readable output to stdout") {
      val world = givenTheBackground()
      whenInvokedWith(world)("-oHP")

      stdoutShouldHoldTheHumanReadableOutput(Then, world)
    }

    val fileArgumentsHoldingHAndP = Seq("-fHP", "-fPH")

    for (argument <- fileArgumentsHoldingHAndP) {
      Scenario(s"-o $argument tests.txt writes the human-readable output to the file tests.txt") {
        val world = givenTheBackground()
        whenInvokedWith(world)("-o", argument, "tests.txt")

        theFileShouldHoldTheHumanReadableOutput(Then, world, "tests.txt")
      }
    }

    val outputArgumentsHoldingOnlyP = Seq(Seq("-oP"), Seq("-fP", "tests.txt"))

    for (arguments <- outputArgumentsHoldingOnlyP) {
      Scenario(s"The tests run under ${arguments.mkString(" ")}") {
        val world = givenTheBackground()
        whenInvokedWith(world)(arguments*)

        theTestShouldHaveRun(Then, world, "pushes")
      }
    }

    val ordersAndRepeatsOfFHwc = Seq("-fHcw", "-fcwH", "-fHHwwcc")

    for (variant <- ordersAndRepeatsOfFHwc) {
      Scenario(s"$variant writes the output that -fHwc writes") {
        val world = givenTheBackground()
        whenInvokedWith(world)("-fHwc", "tests.txt", variant, "other.txt")

        theFileShouldHoldTheSameHumanReadableOutputAs(Then, world, "other.txt", "tests.txt")
      }
    }

    val charactersOnAnOWithNoOutputLetter = Seq("w", "c")

    for (character <- charactersOnAnOWithNoOutputLetter) {
      Scenario(s"-o$character writes no consolidated output to stdout") {
        val world = givenTheBackground()
        whenInvokedWith(world)(s"-o$character")

        stdoutShouldHoldNoConsolidatedOutput(Then, world)
        // A test command that failed before any test started would also hold no consolidated output on stdout.
        shouldHaveRun(world, "pushes")
      }
    }

    val twoOutputFilesNamingOneFile = Seq(
      Seq("-fH", "tests.txt", "-fH", "tests.txt"),
      Seq("-fH", "tests.txt", "-fJ", "tests.txt"),
      Seq("-fH", "tests.txt", "-fJ", "reports/../tests.txt")
    )

    for (arguments <- twoOutputFilesNamingOneFile) {
      Scenario(s"Two -f arguments that name one file fail the test command, naming the file: ${arguments.mkString(" ")}") {
        val world = givenTheBackground()
        val result = whenInvokedWith(world)(arguments*)

        theTestCommandShouldFail(Then, result, "naming tests.txt", "both name ", s"${File.separator}tests.txt")
        neitherTestShouldHaveRun(And, world)
        stdoutShouldHoldNoConsolidatedOutput(And, world)
      }
    }
  }
}
