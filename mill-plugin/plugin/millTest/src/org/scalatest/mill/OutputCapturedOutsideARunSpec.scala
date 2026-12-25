package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutputCapturedOutsideARunSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with GherkinKeywords
    with should.Matchers
    with JvmTestModulesSteps
    with TaskOutputSteps
    with CheckingSteps {

  private def givenTheAppAndLibBackground(): TaskOutputWorld = {
    val world = new TaskOutputWorld
    theBuildHasTheJvmTestModules(Given, world.addJvmTestModules, "app.test", "lib.test")
    world
  }

  Feature("Output captured outside a run") {
    Rule("A task's output is captured against the one selected test module whose tests depend on the task") {
      Scenario("Compiler output of a module upstream of one selected test module is captured against that test module") {
        val world = givenTheAppAndLibBackground()
        dependsOnTheModule(Given, world, "app.test", "app")
        priyaIsRunningScalatestTestOnOnly(And, world, "app.test")

        whenCompilingWritesTheLine(world, "app", "[warn] unused import")

        shouldHaveTheLineCapturedAgainstIt(Then, world.linesCapturedAgainst, "app.test", "[warn] unused import")
      }

      Scenario("Output of the check of a selected test module is captured against that module") {
        val world = givenTheAppAndLibBackground()
        priyaIsRunningScalatestTestOn(Given, world, "app.test")

        whenCheckingWritesTheLine(world, "app.test", "resolving app.test")

        shouldHaveTheLineCapturedAgainstIt(Then, world.linesCapturedAgainst, "app.test", "resolving app.test")
      }

      Scenario("Output that Mill's test runner writes for a selected test module outside any run is captured against that module") {
        val world = givenTheAppAndLibBackground()
        priyaIsRunningScalatestTestOn(Given, world, "app.test")

        whenMillsTestRunnerWritesTheLineOutsideAnyRun(world, "app.test", "starting 2 test workers")

        shouldHaveTheLineCapturedAgainstIt(Then, world.linesCapturedAgainst, "app.test", "starting 2 test workers")
      }

      Scenario("Compiler output of a module that two selected test modules depend on is captured against the root") {
        val world = givenTheAppAndLibBackground()
        bothDependOnTheModule(Given, world, "app.test", "lib.test", "core")
        priyaIsRunningScalatestTestOn(And, world, "app.test", "lib.test")

        whenCompilingWritesTheLine(world, "core", "[warn] deprecated API")

        theRootShouldHaveTheLineCapturedAgainstIt(Then, world, "[warn] deprecated API")
      }
    }

    Rule("`scalatest/test`'s own output is captured against the root") {
      Scenario("Output of `scalatest/test`'s own task is captured against the root") {
        val world = givenTheAppAndLibBackground()
        theConsolidationIsOpen(Given, world, "app.test")

        whenScalatestTestsOwnTaskWritesTheLine(world, "waiting for 2 test workers")

        theRootShouldHaveTheLineCapturedAgainstIt(Then, world, "waiting for 2 test workers")
      }
    }

    Rule("What `scalatest/test`'s tasks write is withheld from Mill's console, except what its own task writes once the consolidation has ended") {
      Scenario("A compile warning written while the consolidation is open is withheld from Mill's console") {
        val world = givenTheAppAndLibBackground()
        theConsolidationIsOpen(Given, world, "app.test")

        whenCompilingWritesTheLine(world, "app.test", "[warn] unused import")

        millsConsoleShouldNotShowTheLineOutsideTheConsolidatedOutput(Then, world, "[warn] unused import")
      }

      Scenario("Output that `scalatest/test`'s own task writes after the consolidation ends reaches Mill's console") {
        val world = givenTheAppAndLibBackground()
        theConsolidationHasEnded(Given, world, "app.test")

        whenScalatestTestsOwnTaskWritesTheLine(world, "closing 2 test workers")

        millsConsoleShouldShowTheLine(Then, world, "closing 2 test workers")
      }
    }

    Rule("Mill's own lines reporting that a task of a nested evaluation failed are neither shown on Mill's console nor captured") {
      Scenario("Mill's line that a compile failed is withheld from Mill's console") {
        val world = givenTheAppAndLibBackground()
        priyaIsRunningScalatestTestOn(Given, world, "app.test")

        whenCompilingFails(world, "app.test")

        millsConsoleShouldNotShowTheLine(Then, world, "[error] app.test.compile task failed")
      }

      Scenario("Mill's line that a compile failed is not captured") {
        val world = givenTheAppAndLibBackground()
        priyaIsRunningScalatestTestOn(Given, world, "app.test")

        whenCompilingFails(world, "app.test")

        shouldNotHaveTheLineCapturedAgainstIt(Then, world.linesCapturedAgainst, "app.test", "[error] app.test.compile task failed")
      }
    }

    Rule("A captured line is the text that the task wrote") {
      Scenario("A coloured compile warning is captured as its plain text on stderr") {
        val world = givenTheAppAndLibBackground()
        priyaIsRunningScalatestTestOn(Given, world, "app.test")
        millPrefixesEachLineThatCompilingWrites(And, world, "app.test", "12] ")

        whenCompilingLogsTheWarningInYellow(world, "app.test", "warn", "unused import")

        shouldHaveTheStderrLineCapturedAgainstIt(Then, world, "app.test", "[warn] unused import")
      }

      Scenario("Each line of a compile error written in one write is captured as a line of its own") {
        val world = givenTheAppAndLibBackground()
        priyaIsRunningScalatestTestOn(Given, world, "app.test")

        whenCompilingLogsTheseLinesInOneWrite(world, "app.test", "[error] not found: value bar", "[error] one error found")

        shouldHaveTheStderrLineCapturedAgainstIt(Then, world, "app.test", "[error] not found: value bar")
        shouldHaveTheStderrLineCapturedAgainstItAfterTheLine(And, world, "app.test", "[error] one error found", "[error] not found: value bar")
      }
    }
  }
}
