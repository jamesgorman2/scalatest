package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutputCapturedOutsideARunSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with BuildSteps
    with TestCommandInvocationSteps
    with TaskOutputSteps {

  private def givenTheAppAndLibBackground(): TaskOutputWorld = {
    val world = new TaskOutputWorld
    theBuildHasTheJvmTestModules(Given, world.addJvmTestModules, "app.test", "lib.test")
    world
  }

  Feature("Output captured outside a run") {
    info("Mill runs the selected test modules' tests in an evaluation nested inside the test command. Before that evaluation, the test command checks each selected JVM test module in another nested evaluation, the check.")
    info("The output that a task of either evaluation, or the test command's own task, writes outside any run is captured against the most specific node it can be tied to.")

    info("Rule: Output that the check writes before the consolidation starts is captured once the consolidation starts")
    info("The test command holds the check's output until the consolidation starts, then captures each line against the node that any other output of the same task is captured against.")
    info("Where the test command stops before the consolidation starts, the test command writes the check's output to Mill's console.")

    Scenario("Output of the check of a selected test module is captured against that module") {
      val world = givenTheAppAndLibBackground()
      priyaIsRunningTheTestCommandOn(Given, world.runTestCommandOn, "app.test")

      nestedTaskWritesTheLine(When, world, "checking", "app.test", "writes", "resolving app.test")

      shouldHaveTheLineCapturedAgainstIt(Then, world, "app.test", "resolving app.test")
    }

    Scenario("Output of the check reaches Mill's console where the test command stops before the consolidation starts") {
      val world = givenTheAppAndLibBackground()
      priyaIsRunningTheTestCommandOn(Given, world.runTestCommandOn, "app.test")
      nestedTaskWritesTheLine(And, world, "checking", "app.test", "wrote", "resolving app.test")

      whenTheTestCommandStopsBeforeTheConsolidationStarts(world)

      millsConsoleShouldShowTheLine(Then, world, "resolving app.test")
    }

    info("Rule: Captured output is withheld from Mill's console")
    info("The consolidation starts once the test command has checked each selected JVM test module, before any test starts.")
    info("The consolidation ends once every run has ended, before the test command writes the consolidated output.")
    info("Output that the test command's own task writes before the consolidation starts is not captured, and reaches Mill's console.")
    info("Output written after the consolidation ends is not captured, and reaches Mill's console.")

    Scenario("A compile warning written while the consolidation is open is withheld from Mill's console") {
      val world = givenTheAppAndLibBackground()
      theConsolidationIsOpen(Given, world, "app.test")

      nestedTaskWritesTheLine(When, world, "compiling", "app.test", "writes", "[warn] unused import")

      millsConsoleShouldNotShowTheLineOutsideTheConsolidatedOutput(Then, world, "[warn] unused import")
    }

    Scenario("Output written after the consolidation ends reaches Mill's console") {
      val world = givenTheAppAndLibBackground()
      theConsolidationHasEnded(Given, world, "app.test")

      whenTheTestCommandWritesTheLine(world, "closing 2 test workers")

      millsConsoleShouldShowTheLine(Then, world, "closing 2 test workers")
    }
  }
}
