package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ConsolidatedRunSpec extends AnyWordSpec with should.Matchers with BuiltTrees {

  private def runFailedWith(outcome: Option[NodeOutcome]): Boolean =
    ConsolidatedRun(RunNumber(1), outcome, reason = None, runHolding(suiteNode("StackSpec")(testNode("pops", BuiltExecution.succeeded)))).failed

  "A run whose suites have not failed" when {
    "it is aborted" should {
      "have failed" in {
        runFailedWith(Some(NodeOutcome.Aborted)) shouldBe true
      }
    }
    "it is stopped" should {
      "have failed" in {
        runFailedWith(Some(NodeOutcome.Stopped)) shouldBe true
      }
    }
    "it has no outcome" should {
      "not have failed" in {
        runFailedWith(None) shouldBe false
      }
    }
  }
}
