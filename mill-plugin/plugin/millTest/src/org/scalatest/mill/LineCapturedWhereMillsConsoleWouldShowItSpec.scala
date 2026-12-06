package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class LineCapturedWhereMillsConsoleWouldShowItSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with GherkinKeywords
    with should.Matchers
    with JvmTestModulesSteps
    with CapturedOutputSteps
    with MillsDebugOutputSteps {

  private def givenTheAppAndLibBackground(): NestedEvaluationWorld = {
    val world = new NestedEvaluationWorld
    theBuildHasTheJvmTestModules(Given, world.addJvmTestModules, "app.test", "lib.test")
    world
  }

  Feature("Output captured outside a run") {
    info("Mill runs the selected test modules' tests in an evaluation nested inside the test command. Before that evaluation, the test command checks each selected JVM test module in another nested evaluation, the check.")
    info("The output that a task of either evaluation, or the test command's own task, writes outside any run is captured against the most specific node it can be tied to.")

    Rule("A line is captured only where Mill's console would have shown it") {
      info("Mill's log level decides which lines Mill's console would have shown.")
      info("A debug line, for example, is captured only where Mill's debug output is on.")

      Scenario("A debug line is captured where Mill's debug output is on") {
        val world = givenTheAppAndLibBackground()
        priyaIsRunningTheTestCommandWithMillsDebugOutput(Given, world, "app.test", debugOutput = true)

        whenCompilingWritesTheDebugLine(world, "app.test", "3 sources invalidated")

        shouldHaveTheLineCapturedAgainstIt(Then, world.endTestCommandAndReadLinesCapturedAgainst, "app.test", "3 sources invalidated")
      }

      Scenario("A debug line is not captured where Mill's debug output is off") {
        val world = givenTheAppAndLibBackground()
        priyaIsRunningTheTestCommandWithMillsDebugOutput(Given, world, "app.test", debugOutput = false)

        whenCompilingWritesTheDebugLine(world, "app.test", "3 sources invalidated")

        shouldNotHaveTheLineCapturedAgainstIt(Then, world.endTestCommandAndReadLinesCapturedAgainst, "app.test", "3 sources invalidated")
      }
    }
  }
}
