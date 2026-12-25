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

  private def givenTheAppAndLibBackground(): TaskOutputWorld = {
    val world = new TaskOutputWorld
    theBuildHasTheJvmTestModules(Given, world.addJvmTestModules, "app.test", "lib.test")
    world
  }

  Feature("Output captured outside a run") {
    Rule("Output of another task named on the same `mill` command line is not captured") {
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
