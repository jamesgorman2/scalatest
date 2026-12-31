package org.scalatest.mill.workers

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.testresults.state.ExecutionNode
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.consolidation.testresults.state.ScopeState
import org.scalatest.consolidation.testresults.state.SuiteState
import org.scalatest.consolidation.testresults.state.TestState
import org.scalatest.events.TestClassName
import org.scalatest.events.TestEvent
import org.scalatest.events.TestEventLogDecoder
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.FrameworkRun
import org.scalatest.mill.InMemoryTestClass
import org.scalatest.mill.RunnableTestClasses.ledger
import org.scalatest.mill.RunnableTestClasses.wrappedLedger
import org.scalatest.mill.SelectedModulesConsolidation

final class WorkerResultOfALostLogSpec extends AnyFreeSpec with should.Matchers {

  private val ledgerSuite: TestClassName = TestClassName("org.scalatest.mill.LedgerSuite")

  private val ledgerAuditSuite: TestClassName = TestClassName("org.scalatest.mill.LedgerAuditSuite")

  private val ledgerWrapper: TestClassName = TestClassName("org.scalatest.mill.LedgerWrapper")

  private final case class ShownTest(suite: TestClassName, name: TestName, outcome: Option[NodeResultState])

  /** Runs the test class with ScalaTest's `Framework`, then ends the run's test event log just before its first test starts. */
  private def testsShownAfterLogIsLost(testClass: InMemoryTestClass): Vector[ShownTest] = {
    val frameworkRun = FrameworkRun.of(haltOnFailure = false, testClass)
    val moduleName = ModuleName("core.test")
    val consolidation = SelectedModulesConsolidation.start(Seq(moduleName))
    val consolidatedRun = consolidation.module(moduleName).addRun(None)
    frameworkRun.eventLog.takeWhile(!startsTest(_)).foreach(line => consolidatedRun.add(RunEvent.decode(line)))
    consolidatedRun.workerEnded(Some(frameworkRun.workerResult))
    consolidatedRun.end()
    for {
      module <- consolidation.state.modules
      run <- module.runs
      suite <- run.suites
      test <- testsOf(suite)
    } yield test
  }

  private def startsTest(line: String): Boolean =
    TestEventLogDecoder.decode(line) match {
      case TestEventLogEvent.ScalaTestEvent(_, _: TestEvent.TestStarting) => true
      case _ => false
    }

  private def testsOf(suite: SuiteState): Vector[ShownTest] = suite.children.flatMap(testsBelow(suite.className, _))

  private def testsBelow(suite: TestClassName, node: ExecutionNode): Vector[ShownTest] =
    node match {
      case nested: SuiteState => testsOf(nested)
      case scope: ScopeState => scope.children.flatMap(testsBelow(suite, _))
      case test: TestState => Vector(ShownTest(suite, TestName(test.name), test.outcome))
    }

  private def incomplete(suite: TestClassName, name: String): ShownTest = ShownTest(suite, TestName(name), Some(NodeResultState.Aborted(AbortCause.Incomplete)))

  "If the test event log of a run of ScalaTest's own runner ends before the first test starts, but the worker writes its result" - {
    "each test of a test class is incomplete, and each test of its nested suite is incomplete in the nested suite" in {
      testsShownAfterLogIsLost(ledger) shouldBe Vector(
        incomplete(ledgerSuite, "opens the ledger"),
        incomplete(ledgerSuite, "closes the ledger"),
        incomplete(ledgerSuite, "archives the ledger"),
        incomplete(ledgerAuditSuite, "audits the ledger")
      )
    }

    "each test of a test class's wrapper suite is incomplete in the wrapper suite" in {
      testsShownAfterLogIsLost(wrappedLedger) shouldBe Vector(incomplete(ledgerWrapper, "opens WrappedLedger"))
    }
  }
}
