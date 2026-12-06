package org.scalatest.consolidation

import org.scalatest.events.RunOutcome
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class AssembledEventStreamSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  "An assembled event stream" when {

    "its run reported that it aborted while a test that would abort a completed run has no closing event" should {
      val eventStream = assembledEventStream(
        Vector(suiteNode("CalculatorSuite")(testNode("adds", BuiltExecution.aborted.copy(abortsACompletedRun = true)))),
        recordedOutcome = Some(RunOutcome.Aborted)
      )
      "keep the outcome aborted" in {
        eventStream.outcome shouldBe Some(NodeOutcome.Aborted)
      }
      "give no reason" in {
        eventStream.abortReason shouldBe None
      }
    }
  }
}
