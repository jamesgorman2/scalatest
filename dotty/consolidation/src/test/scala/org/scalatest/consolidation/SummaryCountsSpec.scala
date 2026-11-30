package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class SummaryCountsSpec extends AnyWordSpec with should.Matchers with BuiltTrees {

  private def runHolding(topLevelSuites: BuiltNode.Suite*): AssembledRun = assembledRun(assembledEventStream(topLevelSuites))

  private def countsOf(runs: AssembledRun*): SummaryCounts = SummaryCounts.of(runs)

  private val oneCompletedSuite: SummaryCounts = SummaryCounts.none.copy(suitesExpected = 1, completed = 1)

  "The summary counts" when {

    "given two runs" should {
      "sum the counts of both" in {
        val first = runHolding(suiteNode("StackSpec")(testNode("pushes", BuiltExecution.succeeded)))
        val second = runHolding(suiteNode("QueueSpec")(testNode("enqueues", BuiltExecution.endedAs(NodeOutcome.Failed))))
        countsOf(first, second) shouldBe SummaryCounts.none.copy(suitesExpected = 2, completed = 2, testsExpected = 2, testsRun = 2, succeeded = 1, failed = 1)
      }
    }

    "given scopes of every outcome" should {
      "count none of them" in {
        val scopes = Vector(None, Some(NodeOutcome.Pending), Some(NodeOutcome.Aborted), Some(NodeOutcome.NotRun))
          .map(outcome => scopeNode("A stack", BuiltExecution(outcome = outcome))())
        countsOf(runHolding(suiteNode("StackSpec")(scopes*))) shouldBe oneCompletedSuite
      }
    }

    "given a test with no outcome" should {
      "count it as expected but not run" in {
        countsOf(runHolding(suiteNode("StackSpec")(testNode("pushes")))) shouldBe oneCompletedSuite.copy(testsExpected = 1)
      }
    }

    "given suites and tests below a suite, a scope and a test" should {
      "count each of them" in {
        val innerSuite = suiteNode("InnerSuite")(testNode("helps", BuiltExecution.succeeded))
        val outerSpec = suiteNode("OuterSpec")(
          suiteNode("NestedSuite")(testNode("nests", BuiltExecution.succeeded)),
          scopeNode("A stack")(testNode("pushes", BuiltExecution.succeeded)),
          testNodeRunning("delegates", BuiltExecution.succeeded)(innerSuite)
        )
        countsOf(runHolding(outerSpec)) shouldBe SummaryCounts.none.copy(suitesExpected = 3, completed = 3, testsExpected = 4, testsRun = 4, succeeded = 4)
      }
    }
  }
}
