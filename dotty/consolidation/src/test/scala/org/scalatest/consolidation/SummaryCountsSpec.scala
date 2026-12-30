package org.scalatest.consolidation

import org.scalatest.events.TestRunPart
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class SummaryCountsSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private def countsOf(runs: BuiltRun*): SummaryCounts = SummaryCounts.of(stateOfRuns(runs*).modules)

  private val oneCompletedSuite: SummaryCounts = SummaryCounts.none.copy(suitesExpected = 1, completed = 1)

  "The summary counts" when {

    "given two runs" should {
      "sum the counts of both" in {
        val first = runHolding(suiteNode("StackSpec")(testNode("pushes", BuiltExecution.succeeded)))
        val second = runHolding(suiteNode("QueueSpec")(testNode("enqueues", endedByFailure("TestFailed"))))
        countsOf(first, second) shouldBe SummaryCounts.none.copy(suitesExpected = 2, completed = 2, testsExpected = 2, testsRun = 2, succeeded = 1, failed = 1)
      }
    }

    "given scopes of every outcome" should {
      "count none of them" in {
        val scopes = Vector(BuiltExecution.succeeded, BuiltExecution.pending, BuiltExecution.unclosed, BuiltExecution.notRun)
          .map(execution => scopeNode("A stack", execution)())
        countsOf(runHolding(suiteNode("StackSpec")(scopes*))) shouldBe oneCompletedSuite
      }
    }

    "given a test class that a run started on, and did not build a suite from" should {
      "count it as an aborted suite" in {
        val state = stateOfRunFrom(TestRunPart.Events("""test class "samples.LedgerSuite" starting"""))
        SummaryCounts.of(state.modules) shouldBe SummaryCounts.none.copy(suitesExpected = 1, aborted = 1)
      }
    }

    "given a test with no outcome, in a run that has not ended" should {
      "count it as expected but not run" in {
        val run = builtRun(Vector(suiteNode("StackSpec")(testNode("pushes", BuiltExecution.unclosed))), ends = false)
        countsOf(run) shouldBe oneCompletedSuite.copy(testsExpected = 1)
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
