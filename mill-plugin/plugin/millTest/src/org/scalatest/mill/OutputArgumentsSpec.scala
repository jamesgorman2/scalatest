package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutputArgumentsSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with BuildSteps
    with ScalatestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  Feature("Output arguments") {

    Scenario("A bare -o without an -f fails scalatest/test before any test starts") {
      ScalatestCommandWorld.within { world =>
        givenTheBackground(world)
        val run = whenInvokedWith(world)("-o")

        millShouldReportScalatestTestFailed(Then, run, "saying that no output is specified", "no output specified")
        neitherTestShouldHaveRun(And, world)
        stdoutShouldHoldNoConsolidatedOutput(And, run)
      }
    }

    val outputArgumentsNotTaken = Seq(
      (Seq("-oJ"), "-oJ", "unexpected argument -oJ"),
      (Seq("-oD"), "-oD", "unexpected argument -oD"),
      (Seq("-ow"), "-ow", "unexpected argument -ow"),
      (Seq("-oc"), "-oc", "unexpected argument -oc"),
      (Seq("-oHz"), "z", "human-readable output does not take z"),
      (Seq("-fJH", "tests.txt"), "H", "JSON output does not take H"),
      (Seq("-fHC", "tests.txt"), "C", "human-readable output does not take C"),
      (Seq("-fw", "tests.txt"), "-fw", "unexpected argument -fw"),
      (Seq("-fJw", "report.json"), "w", "JSON output does not take w"),
      (Seq("-fJd", "report.json"), "d", "JSON output does not take d"),
      (Seq("-fJwd", "report.json"), "w and d", "JSON output does not take w or d")
    )

    for ((arguments, named, message) <- outputArgumentsNotTaken) {
      Scenario(s"The output argument ${arguments.head} fails scalatest/test before any test starts") {
        ScalatestCommandWorld.within { world =>
          givenTheBackground(world)
          val run = whenInvokedWith(world)(arguments*)

          millShouldReportScalatestTestFailed(Then, run, s"naming $named", message)
          neitherTestShouldHaveRun(And, world)
          stdoutShouldHoldNoConsolidatedOutput(And, run)
        }
      }
    }

    Scenario("The output argument -ow beside -fH tests.txt fails scalatest/test before any test starts") {
      ScalatestCommandWorld.within { world =>
        givenTheBackground(world)
        val run = whenInvokedWith(world)("-ow", "-fH", "tests.txt")

        millShouldReportScalatestTestFailed(Then, run, "naming -ow", "unexpected argument -ow")
        neitherTestShouldHaveRun(And, world)
        stdoutShouldHoldNoConsolidatedOutput(And, run)
        And("no file should exist at tests.txt")
        world.files.exists("tests.txt") shouldBe false
      }
    }

    val twoOutputFilesNamingOneFile = Seq(
      Seq("-fH", "tests.txt", "-fH", "tests.txt"),
      Seq("-fH", "tests.txt", "-fJ", "tests.txt"),
      Seq("-fH", "tests.txt", "-fJ", "reports/../tests.txt")
    )

    for (arguments <- twoOutputFilesNamingOneFile) {
      Scenario(s"Two -f arguments that name one file fail scalatest/test, naming the file: ${arguments.mkString(" ")}") {
        ScalatestCommandWorld.within { world =>
          givenTheBackground(world)
          val run = whenInvokedWith(world)(arguments*)

          millShouldReportScalatestTestFailed(Then, run, "naming tests.txt", s"duplicate output file ${world.files.pathOf("tests.txt")}")
          neitherTestShouldHaveRun(And, world)
          stdoutShouldHoldNoConsolidatedOutput(And, run)
        }
      }
    }

    val charactersNotTaken = Seq(
      "-oPt" -> "t",
      "-oHPt" -> "t",
      "-fHt tests.txt" -> "t",
      "-fPc tests.txt" -> "c"
    )

    for ((argument, character) <- charactersNotTaken) {
      Scenario(s"A character that the output does not take fails `scalatest/test` before any test starts: $argument") {
        ScalatestCommandWorld.within { world =>
          Given("Priya's build has a module with tests")
          world.addJvmTestModules(Seq("core.test"))

          When(s"Priya gives `scalatest/test` the output argument `$argument`")
          val run = world.build.scalatestTest("core.test" +: argument.split(" ").toSeq*)

          Then(s"`scalatest/test` should fail, naming `$character`")
          failureMessageOf(run) should endWith(s"does not take $character")

          And("no test should start")
          world.build.testsRun shouldBe empty
        }
      }
    }
  }
}
