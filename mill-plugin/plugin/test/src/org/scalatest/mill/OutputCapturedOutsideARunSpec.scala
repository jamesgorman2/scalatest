package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutputCapturedOutsideARunSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with GherkinKeywords
    with should.Matchers
    with BuildSteps
    with TestCommandInvocationSteps
    with TaskOutputSteps
    with CheckingSteps {

  private def givenTheAppAndLibBackground[W <: JvmTestModulesDriver](world: W): W = {
    theBuildHasTheJvmTestModules(Given, world.addJvmTestModules, "app.test", "lib.test")
    world
  }

  Feature("Output captured outside a run") {
    info("Mill runs the selected test modules' tests in an evaluation nested inside `scalatest/test`. Before that evaluation, `scalatest/test` checks each selected JVM test module in another nested evaluation, the check.")
    info("`scalatest/test`'s own output is what is written on `scalatest/test`'s own thread, or in work that the thread hands to Mill's task pool, outside a task of either evaluation.")
    info("The output that a task of either evaluation writes outside any run, and `scalatest/test`'s own output, are captured against the most specific node they can be tied to.")

    Rule("A task's output is captured against the one selected test module whose tests depend on the task") {
      info("A selected test module's tests depend on a task where the task is that module's own or is upstream of that module's tests.")
      info("A module's own tasks include the check of that module and each task that runs that module's tests.")
      info("The output that Mill's test runner writes for a module outside any run is output of the task that runs that module's tests.")
      info("Where the tests of two or more selected test modules depend on the task, or the tests of none do, the task's output is captured against the root.")

      Scenario("Compiler output of a module upstream of one selected test module is captured against that test module") {
        val world = givenTheAppAndLibBackground(new TaskOutputWorld)
        dependsOnTheModule(Given, world, "app.test", "app")
        priyaIsRunningScalatestTestOnOnly(And, world, "app.test")

        whenCompilingWritesTheLine(world, "app", "[warn] unused import")

        shouldHaveTheLineCapturedAgainstIt(Then, world.endScalatestTestAndReadLinesCapturedAgainst, "app.test", "[warn] unused import")
      }

      Scenario("Output that Mill's test runner writes for a selected test module outside any run is captured against that module") {
        val world = givenTheAppAndLibBackground(new TaskOutputWorld)
        priyaIsRunningScalatestTestOn(Given, world.startScalatestTestOn, "app.test")

        whenMillsTestRunnerWritesTheLineOutsideAnyRun(world, "app.test", "starting 2 test workers")

        shouldHaveTheLineCapturedAgainstIt(Then, world.endScalatestTestAndReadLinesCapturedAgainst, "app.test", "starting 2 test workers")
      }

      Scenario("Compiler output of a module that two selected test modules depend on is captured against the root") {
        val world = givenTheAppAndLibBackground(new TaskOutputWorld)
        bothDependOnTheModule(Given, world, "app.test", "lib.test", "core")
        priyaIsRunningScalatestTestOn(And, world.startScalatestTestOn, "app.test", "lib.test")

        whenCompilingWritesTheLine(world, "core", "[warn] deprecated API")

        theRootShouldHaveTheLineCapturedAgainstIt(Then, world, "[warn] deprecated API")
      }
    }

    Rule("Output that the check writes before the consolidation starts is captured once the consolidation starts") {
      info("`scalatest/test` holds the check's output until the consolidation starts, then captures each line against the node that any other output of the same task is captured against.")
      info("Where `scalatest/test` stops before the consolidation starts, `scalatest/test` writes the check's output to Mill's console.")

      Scenario("Output of the check of a selected test module is captured against that module") {
        val world = givenTheAppAndLibBackground(new CheckOutputWorld)
        priyaIsRunningScalatestTestOn(Given, world.selectTestModules, "app.test")

        whenCheckingWritesTheLine(world, "app.test", "resolving app.test")

        shouldHaveTheLineCapturedAgainstIt(Then, world.linesCapturedAgainst, "app.test", "resolving app.test")
      }

      Scenario("Output of the check reaches Mill's console where `scalatest/test` stops before the consolidation starts") {
        val world = givenTheAppAndLibBackground(new CheckOutputWorld)
        priyaIsRunningScalatestTestOn(Given, world.selectTestModules, "app.test")
        checkingWroteTheLine(And, world, "app.test", "resolving app.test")

        whenScalatestTestStopsBeforeTheConsolidationStarts(world)

        millsConsoleShouldShowTheLine(Then, world, "resolving app.test")
      }
    }

    Rule("`scalatest/test`'s own output is captured against the root") {
      info("`scalatest/test`'s own output includes the output of `scalatest/test`'s own task.")
      info("`scalatest/test`'s own output also includes what Mill writes to standard output or standard error rather than through its logger.")

      Scenario("Output of `scalatest/test`'s own task is captured against the root") {
        val world = givenTheAppAndLibBackground(new TaskOutputWorld)
        theConsolidationIsOpen(Given, world, "app.test")

        whenScalatestTestsOwnTaskWritesTheLine(world, "waiting for 2 test workers")

        theRootShouldHaveTheLineCapturedAgainstIt(Then, world, "waiting for 2 test workers")
      }
    }

    Rule("Output is captured, and withheld from Mill's console, only until the consolidation ends") {
      info("The consolidation starts once `scalatest/test` has checked each selected JVM test module, before any test starts.")
      info("The consolidation ends once every run has ended, before `scalatest/test` writes the consolidated output.")
      info("Captured output is withheld from Mill's console.")
      info("`scalatest/test`'s own output written before the consolidation starts is not captured, and reaches Mill's console.")
      info("Where a line of `scalatest/test`'s own output is unfinished when the consolidation starts, the part of the line written before the start reaches Mill's console.")
      info("The rest of that line is captured as a line of its own.")
      info("Where a line of `scalatest/test`'s own output is unfinished when the consolidation ends, the part of the line written before the end is captured with no line ending.")
      info("The rest of that line reaches Mill's console.")
      info("Output that any task writes after the consolidation ends is not captured, and reaches Mill's console.")

      Scenario("A compile warning written while the consolidation is open is withheld from Mill's console") {
        val world = givenTheAppAndLibBackground(new TaskOutputWorld)
        theConsolidationIsOpen(Given, world, "app.test")

        whenCompilingWritesTheLine(world, "app.test", "[warn] unused import")

        millsConsoleShouldNotShowTheLineOutsideTheConsolidatedOutput(Then, world, "[warn] unused import")
      }

      Scenario("Output written after the consolidation ends reaches Mill's console") {
        val world = givenTheAppAndLibBackground(new TaskOutputWorld)
        theConsolidationHasEnded(Given, world, "app.test")

        whenScalatestTestsOwnTaskWritesTheLine(world, "closing 2 test workers")

        millsConsoleShouldShowTheLine(Then, world, "closing 2 test workers")
      }
    }

    Rule("Mill's own lines reporting that a task of a nested evaluation failed are neither shown on Mill's console nor captured") {
      info("Mill writes the line `[error] <task> task failed`, such as `[error] app.test.compile task failed`, for each named task that fails in the check or in the evaluation of the tests.")

      // Bound at `NestedTaskLines`: the console shows each write that `NestedTaskLines` passes on, so a line it drops
      // reaches neither the capture nor Mill's console.
      Scenario("Mill's line that a compile failed is withheld from Mill's console") {
        val world = givenTheAppAndLibBackground(TaskOutputWorld.showingEachNestedTaskWriteOnTheConsole())
        priyaIsRunningScalatestTestOn(Given, world.startScalatestTestOn, "app.test")

        whenCompilingFails(world, "app.test")

        millsConsoleShouldNotShowTheLine(Then, world, "[error] app.test.compile task failed")
      }

      Scenario("Mill's line that a compile failed is not captured") {
        val world = givenTheAppAndLibBackground(new TaskOutputWorld)
        priyaIsRunningScalatestTestOn(Given, world.startScalatestTestOn, "app.test")

        whenCompilingFails(world, "app.test")

        shouldNotHaveTheLineCapturedAgainstIt(Then, world.endScalatestTestAndReadLinesCapturedAgainst, "app.test", "[error] app.test.compile task failed")
      }
    }

    Rule("A captured line is the text that the task wrote") {
      info("Mill's console shows each line of a task's output after a prefix that Mill adds, such as `12] `, and Mill may colour the line.")
      info("A task such as a compile may also write colour codes itself.")
      info("A captured line keeps neither Mill's prefix nor any colour codes.")
      info("A task of either evaluation, such as a compile, may write several lines in one write.")
      info("Each `\\n` in such a write ends a line of the write.")
      info("Each line of such a write is captured as a line of its own, in the order written.")
      info("Where the last line of such a write has no `\\n`, that line is captured with no line ending.")
      info("In `scalatest/test`'s own output, each `\\n` ends a line, whichever writes the line spans.")
      info("A captured line keeps the line ending it was written with, `\\n` or `\\r\\n`.")
      info("A line that the task wrote to stdout is captured as stdout output.")
      info("A line that the task wrote to stderr, or logged through Mill's logger at any level, is captured as stderr output.")

      Scenario("A coloured compile warning is captured as its plain text on stderr") {
        val world = givenTheAppAndLibBackground(new TaskOutputWorld)
        priyaIsRunningScalatestTestOn(Given, world.startScalatestTestOn, "app.test")
        millPrefixesEachLineThatCompilingWrites(And, world, "app.test", "12] ")

        whenCompilingLogsTheWarningInYellow(world, "app.test", "warn", "unused import")

        shouldHaveTheStderrLineCapturedAgainstIt(Then, world, "app.test", "[warn] unused import")
      }

      Scenario("Each line of a compile error written in one write is captured as a line of its own") {
        val world = givenTheAppAndLibBackground(new TaskOutputWorld)
        priyaIsRunningScalatestTestOn(Given, world.startScalatestTestOn, "app.test")

        whenCompilingLogsTheseLinesInOneWrite(world, "app.test", "[error] not found: value bar", "[error] one error found")

        shouldHaveTheStderrLineCapturedAgainstIt(Then, world, "app.test", "[error] not found: value bar")
        shouldHaveTheStderrLineCapturedAgainstItAfterTheLine(And, world, "app.test", "[error] one error found", "[error] not found: value bar")
      }
    }
  }
}
