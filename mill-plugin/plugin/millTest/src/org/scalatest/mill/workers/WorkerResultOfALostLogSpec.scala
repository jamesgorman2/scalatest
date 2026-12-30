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
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.FrameworkRun
import org.scalatest.mill.InMemoryTestClass
import org.scalatest.mill.LedgerSuites.ledger
import org.scalatest.mill.LedgerSuites.wrappedLedger
import org.scalatest.mill.SelectedModulesConsolidation

final class WorkerResultOfALostLogSpec extends AnyFreeSpec with should.Matchers {

  private final case class ShownTest(suite: String, name: String, outcome: Option[NodeResultState])

  /** Runs the test class with ScalaTest's `Framework`, then ends the run's test event log just before its first test starts. */
  private def testsShownAfterLogIsLost(testClass: InMemoryTestClass): Vector[ShownTest] = {
    val run = FrameworkRun.of(haltOnFailure = false, testClass)
    val moduleName = ModuleName("core.test")
    val consolidation = SelectedModulesConsolidation.start(Seq(moduleName))
    val consolidatedRun = consolidation.module(moduleName).addRun(None)
    run.eventLog.takeWhile(!startsTest(_)).foreach(line => consolidatedRun.add(RunEvent.decode(line)))
    consolidatedRun.workerEnded(Some(run.workerResult))
    consolidatedRun.end()
    consolidation.state.modules.flatMap(_.runs).flatMap(_.suites).flatMap(testsOf)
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
      case test: TestState => Vector(ShownTest(suite.value.split('.').last, test.name, test.outcome))
    }

  private def incomplete(suite: String, name: String): ShownTest = ShownTest(suite, name, Some(NodeResultState.Aborted(AbortCause.Incomplete)))

  "If the test event log of a run of ScalaTest's own runner is lost before the first test starts, the worker's result shows as incomplete" - {
    "each test of a test class, and each test of its nested suite in the nested suite" in {
      testsShownAfterLogIsLost(ledger) shouldBe Vector(
        incomplete("LedgerSuite", "opens the ledger"),
        incomplete("LedgerSuite", "closes the ledger"),
        incomplete("LedgerSuite", "archives the ledger"),
        incomplete("LedgerAuditSuite", "audits the ledger")
      )
    }

    "each test of a test class's wrapper suite, in the wrapper suite" in {
      testsShownAfterLogIsLost(wrappedLedger) shouldBe Vector(incomplete("LedgerWrapper", "opens WrappedLedger"))
    }
  }
}
