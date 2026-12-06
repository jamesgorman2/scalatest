package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutputOfAnotherTaskOnTheCommandLineSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with GherkinKeywords
    with should.Matchers
    with JvmTestModulesSteps
    with ConsolidationSteps
    with CompilingSteps
    with MillsConsoleSteps
    with SameCommandLineSteps {

  private def givenTheAppAndLibBackground(): TestCommandStreamsWorld = {
    val world = new TestCommandStreamsWorld
    theBuildHasTheJvmTestModules(Given, world.addJvmTestModules, "app.test", "lib.test")
    world
  }

  Feature("Output captured outside a run") {
    info("Mill runs the selected test modules' tests in an evaluation nested inside the test command. Before that evaluation, the test command checks each selected JVM test module in another nested evaluation, the check.")
    info("The output that a task of either evaluation, or the test command's own task, writes outside any run is captured against the most specific node it can be tied to.")

    Rule("Output of another task named on the same `mill` command line is not captured") {
      info("That output reaches Mill's console, even while the consolidation is open.")

      Scenario("Output of another task named on the same `mill` command line reaches Mill's console") {
        val world = givenTheAppAndLibBackground()
        priyaIsCompilingOnTheSameCommandLine(Given, world, "lib", "app.test")
        theConsolidationIsOpen(And, world, "app.test")

        whenCompilingWritesTheLine(world, "lib", "[warn] deprecated API")

        millsConsoleShouldShowTheLine(Then, world, "[warn] deprecated API")
      }
    }
  }
}
