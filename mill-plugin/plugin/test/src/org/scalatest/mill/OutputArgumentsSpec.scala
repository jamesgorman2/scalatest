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

  Feature("Output arguments") {

    Scenario("With a bare -o, stdout holds no consolidated output") {
      val world = givenCoreTestHoldsCalculatorSuite()
      whenInvokedWith(world)("-o")

      stdoutShouldHoldNoConsolidatedOutput(Then, world)
      // An evaluation of `scalatest/test` that failed before any test started would not hold consolidated output on
      // stdout either.
      shouldHaveRun(world, "adds two numbers")
    }

    val outputArgumentsNotTaken = Seq(Seq("-oJ"), Seq("-oD"), Seq("-oHz"), Seq("-fJH", "tests.txt"), Seq("-fHC", "tests.txt"), Seq("-fw", "tests.txt"))

    for (arguments <- outputArgumentsNotTaken) {
      val argument = arguments.head
      Scenario(s"The output argument $argument fails scalatest/test before any test starts") {
        val world = givenTheBackground()
        val result = whenInvokedWith(world)(arguments*)

        millShouldReportScalatestTestFailed(Then, result, s"naming $argument", s"was given: $argument")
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
        // An evaluation of `scalatest/test` that failed before any test started would not hold consolidated output on
        // stdout either.
        shouldHaveRun(world, "pushes")
      }
    }

    val twoOutputFilesNamingOneFile = Seq(
      Seq("-fH", "tests.txt", "-fH", "tests.txt"),
      Seq("-fH", "tests.txt", "-fJ", "tests.txt"),
      Seq("-fH", "tests.txt", "-fJ", "reports/../tests.txt")
    )

    for (arguments <- twoOutputFilesNamingOneFile) {
      Scenario(s"Two -f arguments that name one file fail scalatest/test, naming the file: ${arguments.mkString(" ")}") {
        val world = givenTheBackground()
        val result = whenInvokedWith(world)(arguments*)

        millShouldReportScalatestTestFailed(Then, result, "naming tests.txt", "both name ", s"${File.separator}tests.txt")
        neitherTestShouldHaveRun(And, world)
        stdoutShouldHoldNoConsolidatedOutput(And, world)
      }
    }
  }
}
