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
}
