package org.scalatest.consolidation

import org.scalatest.consolidation.testresults.state.RunResultStateBuilder
import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class SuiteAndTestCountsSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private def countsOfEnded(runs: BuiltRun*): SuiteAndTestCounts = SuiteAndTestCounts.of(endedStateOf(builtModule(runs)))

  private def countsOfOpenRunOf(testClass: String)(eventLog: String): SuiteAndTestCounts = countsOfRunOf(testClass)(eventLog)(_ => ())

  private def countsOfEndedRunOf(testClass: String)(eventLog: String): SuiteAndTestCounts = countsOfRunOf(testClass)(eventLog)(_.end())

  private def countsOfRunOf(testClass: String)(eventLog: String)(finish: RunResultStateBuilder => Unit): SuiteAndTestCounts = {
    val consolidation = started()
    consolidation.module(core).addTestClasses(Vector(TestClassName(testClass)))
    finish(runOfCoreGiven(consolidation, eventLog))
    SuiteAndTestCounts.of(consolidation.state)
  }

  private val ledgerSuiteWithNestedSuite: String =
    """|structure
       |  suite "LedgerSuite", class "samples.LedgerSuite"
       |    suite "AuditSuite", class "samples.AuditSuite"
       |      test "audits", label "- audits"
       |suite "LedgerSuite": SuiteStarting"""

  "The suite and test counts" when {

    "given two runs" should {
      "sum the counts of both" in {
        val first = runHolding(suiteNode("StackSpec")(testNode("pushes", BuiltExecution.succeeded)))
        val second = runHolding(suiteNode("QueueSpec")(testNode("enqueues", endedByFailure("TestFailed"))))
        countsOfEnded(first, second) shouldBe
          SuiteAndTestCounts.none.copy(suitesExpected = 2, suitesSucceeded = 1, suitesFailed = 1, testsExpected = 2, testsSucceeded = 1, testsFailed = 1)
      }
    }

    "given scopes of every outcome" should {
      "count none of them" in {
        val scopes = Vector(BuiltExecution.succeeded, BuiltExecution.pending, BuiltExecution.unclosed, BuiltExecution.notRun)
          .map(execution => scopeNode("A stack", execution)())
        // The last two scopes are aborted, which fails the suite around them.
        countsOfEnded(runHolding(suiteNode("StackSpec")(scopes*))) shouldBe SuiteAndTestCounts.none.copy(suitesExpected = 1, suitesFailed = 1)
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
        countsOfEnded(runHolding(outerSpec)) shouldBe
          SuiteAndTestCounts.none.copy(suitesExpected = 3, suitesSucceeded = 3, testsExpected = 4, testsSucceeded = 4)
      }
    }

    "a run is still building the suite of a test class" should {
      "count the suite as expected, and expect more tests" in {
        countsOfOpenRunOf("samples.LedgerSuite")("""test class "samples.LedgerSuite" starting""") shouldBe
          SuiteAndTestCounts.none.copy(suitesExpected = 1, moreTestsExpected = true)
      }
    }

    "a run ends while it builds the suite of a test class" should {
      "count the suite as aborted, and not expect more tests" in {
        countsOfEndedRunOf("samples.LedgerSuite")("""test class "samples.LedgerSuite" starting""") shouldBe
          SuiteAndTestCounts.none.copy(suitesExpected = 1, suitesAborted = 1)
      }
    }

    "a nested suite has not started" should {
      "count it and its tests as expected, and expect more tests" in {
        countsOfOpenRunOf("samples.LedgerSuite")(ledgerSuiteWithNestedSuite) shouldBe
          SuiteAndTestCounts.none.copy(suitesExpected = 2, testsExpected = 1, moreTestsExpected = true)
      }
    }

    "a suite has ended without starting its nested suite, and the run is open" should {
      "not expect more tests" in {
        val counts = countsOfOpenRunOf("samples.LedgerSuite")(ledgerSuiteWithNestedSuite + "\nsuite \"LedgerSuite\": SuiteCompleted")
        counts.moreTestsExpected shouldBe false
      }
    }

    "a nested suite does not report that it started, but its test has succeeded" should {
      "expect more tests" in {
        val counts = countsOfOpenRunOf("samples.LedgerSuite")(ledgerSuiteWithNestedSuite + "\ntest \"audits\": TestStarting\ntest \"audits\": TestSucceeded")
        counts shouldBe SuiteAndTestCounts.none.copy(suitesExpected = 2, testsExpected = 1, testsSucceeded = 1, moreTestsExpected = true)
      }
    }

    "a suite completed without starting its nested suite, and the run has ended" should {
      "count the nested suite only as expected" in {
        val counts = countsOfEnded(runHolding(suiteNode("LedgerSuite")(suiteNode("AuditSuite", BuiltExecution.notRun)())))
        (counts.suitesExpected, counts.suitesEnded) shouldBe ((2, 1))
      }
    }

    "no test of a module matched, and the module's test classes are unknown" should {
      "leave the module out" in {
        val consolidation = started()
        val module = consolidation.module(core)
        runHoldingSuitesNamed("LedgerSuite").addedTo(module)
        module.noTestsMatched()
        SuiteAndTestCounts.of(consolidation.state) shouldBe SuiteAndTestCounts.none
      }
    }

    "the consolidation ended before a module whose test classes are unknown" should {
      "not expect more suites or tests" in {
        val consolidation = started()
        consolidation.module(core).start()
        SuiteAndTestCounts.of(consolidation.endInto()) shouldBe SuiteAndTestCounts.none
      }
    }
  }
}
