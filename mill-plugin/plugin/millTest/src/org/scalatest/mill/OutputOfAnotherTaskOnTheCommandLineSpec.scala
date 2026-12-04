package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutputOfAnotherTaskOnTheCommandLineSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with TestCommandStreamsSteps {

  Feature("Output captured outside a run") {
    info("Rule: Output is captured, and withheld from Mill's console, only until the consolidation ends")
    info("Output that another task named on the same `mill` command line writes is not captured, and reaches Mill's console.")

    Scenario("Output of another task named on the same `mill` command line reaches Mill's console") {
      val world = new TestCommandStreamsWorld
      priyaNamedTheTaskOnTheSameCommandLine(Given, world, "lib.compile", "app.test")
      theConsolidationIsOpen(And, world, "app.test")

      whenCompilingWritesTheLine(world, "lib", "[warn] deprecated API")

      millsConsoleShouldShowTheLine(Then, world, "[warn] deprecated API")
    }
  }
}
