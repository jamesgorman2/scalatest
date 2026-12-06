package org.scalatest.consolidation

import org.scalatest.events.RunOutcome
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class AssembledEventStreamSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private def failedWhereItsRunEndedAs(outcome: RunOutcome): Boolean =
    assembledEventStream(Vector(suiteNode("StackSpec")(testNode("pops", BuiltExecution.succeeded))), recordedOutcome = Some(outcome)).failed

  "An assembled event stream whose suites have not failed" when {
    "its run reported that it aborted" should {
      "have failed" in {
        failedWhereItsRunEndedAs(RunOutcome.Aborted) shouldBe true
      }
    }
    "its run reported that it stopped" should {
      "have failed" in {
        failedWhereItsRunEndedAs(RunOutcome.Stopped) shouldBe true
      }
    }
    "its run reported that it completed" should {
      "not have failed" in {
        failedWhereItsRunEndedAs(RunOutcome.Completed) shouldBe false
      }
    }
  }

  "An assembled event stream" when {

    "its run reported that it aborted while an opened test has no closing event" should {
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

    "its run reported that it aborted, then its worker ended without writing its result" should {
      val eventStream = assembledEventStream(recordedOutcome = Some(RunOutcome.Aborted), workerEndedWithoutResult = true)
      "keep the outcome aborted" in {
        eventStream.outcome shouldBe Some(NodeOutcome.Aborted)
      }
      "give no reason" in {
        eventStream.abortReason shouldBe None
      }
    }

    "its run reported that it stopped, then its worker ended without writing its result" should {
      "keep the outcome stopped" in {
        assembledEventStream(recordedOutcome = Some(RunOutcome.Stopped), workerEndedWithoutResult = true).outcome shouldBe Some(NodeOutcome.Stopped)
      }
    }
  }
}
