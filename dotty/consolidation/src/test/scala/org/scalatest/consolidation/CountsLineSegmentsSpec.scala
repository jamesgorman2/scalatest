package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.tools.AnsiCyan
import org.scalatest.tools.AnsiGreen
import org.scalatest.wordspec.AnyWordSpec

final class CountsLineSegmentsSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  "The segments of the counts line" when {

    "nothing has ended" should {
      "be one cyan segment" in {
        CountsLine.of(started().endInto()) shouldBe Vector(Segment("Suites: 0/0. Tests: 0/0", AnsiCyan))
      }
    }

    "a suite and its test have succeeded" should {
      "be one segment for each stretch of one colour" in {
        val suite = suiteNode("StackSuite")(testNode("pushes", BuiltExecution.succeeded))
        CountsLine.of(endedStateOf(builtModule(Vector(runHolding(suite))))) shouldBe Vector(
          Segment("Suites: 1/1: ", AnsiCyan),
          Segment("1 succeeded", AnsiGreen),
          Segment(". Tests: 1/1: ", AnsiCyan),
          Segment("1 succeeded", AnsiGreen)
        )
      }
    }
  }

  "The text that progress output shows" when {

    "a module has failed to start, and no other module's test classes are known" should {
      "be the discovery message, as one cyan segment" in {
        val consolidation = started()
        consolidation.module(core).failedToStart("core.test did not compile")
        consolidation.module(ModuleName("app.test")).start()

        CountsLine.orDiscoveryMessage(consolidation.state) shouldBe Vector(Segment("Discovering Suites to run...", AnsiCyan))
      }
    }
  }
}
