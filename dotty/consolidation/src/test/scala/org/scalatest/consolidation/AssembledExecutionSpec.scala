package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class AssembledExecutionSpec extends AnyWordSpec with should.Matchers with BuiltTrees {

  private def failed(name: String, suite: BuiltNode.Suite): Boolean =
    assembledTopLevelSuites(suite).flatMap(_.withDescendants).find(_.name == name).getOrElse(fail(s"the tree holds no node named $name")).failed

  private def testFailedWith(outcome: NodeOutcome): Boolean =
    failed("pops", suiteNode("StackSpec")(testNode("pops", BuiltExecution.endedAs(outcome))))

  private def scopeFailedWith(execution: BuiltExecution): Boolean =
    failed("A Stack", suiteNode("StackSpec")(scopeNode("A Stack", execution)(testNode("pops", BuiltExecution.succeeded))))

  "A test" when {
    "it succeeded" should {
      "not have failed" in {
        testFailedWith(NodeOutcome.Succeeded) shouldBe false
      }
    }
    "it failed" should {
      "have failed" in {
        testFailedWith(NodeOutcome.Failed) shouldBe true
      }
    }
    "it is ignored" should {
      "not have failed" in {
        testFailedWith(NodeOutcome.Ignored) shouldBe false
      }
    }
    "it is aborted" should {
      "have failed" in {
        testFailedWith(NodeOutcome.Aborted) shouldBe true
      }
    }
    "it is not run" should {
      "have failed" in {
        testFailedWith(NodeOutcome.NotRun) shouldBe true
      }
    }
  }

  "A scope whose tests all succeeded" when {
    "it is pending" should {
      "not have failed" in {
        scopeFailedWith(BuiltExecution.pending) shouldBe false
      }
    }
    "it is aborted" should {
      "have failed" in {
        scopeFailedWith(BuiltExecution.aborted) shouldBe true
      }
    }
    "it is not run" should {
      "have failed" in {
        scopeFailedWith(BuiltExecution.notRun) shouldBe true
      }
    }
    "it has no outcome" should {
      "not have failed" in {
        scopeFailedWith(BuiltExecution()) shouldBe false
      }
    }
  }

  "A suite whose tests all succeeded" when {
    "it is aborted" should {
      "have failed" in {
        failed("StackSpec", suiteNode("StackSpec", BuiltExecution.aborted)(testNode("pops", BuiltExecution.succeeded))) shouldBe true
      }
    }
  }
}
