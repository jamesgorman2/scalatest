package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class AssembledExecutionSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private def nodeFailed(name: String, suite: BuiltNode.Suite): Boolean = nodeNamedAmong(assembledTopLevelSuites(suite), name).failed

  private def testFailedWith(outcome: NodeOutcome): Boolean =
    nodeFailed("pops", suiteNode("StackSpec")(testNode("pops", BuiltExecution.endedAs(outcome))))

  private def scopeFailedWith(execution: BuiltExecution): Boolean =
    nodeFailed("A Stack", suiteNode("StackSpec")(scopeNode("A Stack", execution)(testNode("pops", BuiltExecution.succeeded))))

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
    "it succeeded after running a suite whose test failed" should {
      "have failed" in {
        val helperSpec = suiteNode("HelperSpec")(testNode("helps", BuiltExecution.endedAs(NodeOutcome.Failed)))
        nodeFailed("runs the helper", suiteNode("OuterSpec")(testNodeRunning("runs the helper", BuiltExecution.succeeded)(helperSpec))) shouldBe true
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
    "it has no outcome" should {
      "not have failed" in {
        scopeFailedWith(BuiltExecution()) shouldBe false
      }
    }
  }

  "A scope whose only test is ignored" when {
    "it is not run" should {
      "have failed" in {
        nodeFailed("A Stack", suiteNode("StackSpec")(scopeNode("A Stack", BuiltExecution.notRun)(testNode("pops", BuiltExecution.ignored)))) shouldBe true
      }
    }
  }

  "A suite whose tests all succeeded" when {
    "it is aborted" should {
      "have failed" in {
        nodeFailed("StackSpec", suiteNode("StackSpec", BuiltExecution.aborted)(testNode("pops", BuiltExecution.succeeded))) shouldBe true
      }
    }
  }

  "A suite whose only test is ignored" when {
    "it is not run" should {
      "have failed" in {
        nodeFailed("StackSpec", suiteNode("StackSpec", BuiltExecution.notRun)(testNode("pops", BuiltExecution.ignored))) shouldBe true
      }
    }
  }
}
