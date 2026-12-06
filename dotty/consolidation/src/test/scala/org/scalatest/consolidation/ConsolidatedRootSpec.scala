package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ConsolidatedRootSpec extends AnyWordSpec with should.Matchers with BuiltTrees {

  private val moduleThatHasNotFailed: ConsolidatedModule = consolidatedModule(Vector(runHolding(suiteNode("StackSpec")(testNode("pops", BuiltExecution.succeeded)))))

  "The root, whose modules have not failed," when {
    "a failure is attached to it" should {
      "have failed" in {
        consolidatedRoot(Vector(moduleThatHasNotFailed), attachments = Attachments.none.withFailure("evaluator lost")).failed shouldBe true
      }
    }
    "nothing is attached to it" should {
      "not have failed" in {
        consolidatedRoot(Vector(moduleThatHasNotFailed)).failed shouldBe false
      }
    }
  }
}
