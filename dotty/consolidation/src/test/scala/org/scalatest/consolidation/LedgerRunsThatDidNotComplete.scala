package org.scalatest.consolidation

import org.scalatest.Assertions
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.events.RunOutcome
import org.scalatest.events.TestClassName

/**
 * States of the module `samples`, each with one run of `LedgerSuite`, which did not complete. If the run ended, the
 * module also has the test class `InvoiceSuite`, which the run did not start on. In `LedgerSuite`:
 *
 *  - the test "exits" ran, and has no closing event;
 *  - the test "closes", the scope "at the end of the year" and the nested suite `AuditSuite` never started.
 */
private[consolidation] trait LedgerRunsThatDidNotComplete extends ConsolidatedRuns { this: Assertions =>

  private val samples: ModuleName = ModuleName("samples")

  private val testClasses: Vector[TestClassName] = Vector("samples.LedgerSuite", "samples.InvoiceSuite").map(TestClassName(_))

  private def ledgerSuiteWith(execution: BuiltExecution): BuiltNode.Suite =
    suiteNode("LedgerSuite", execution)(
      testNode("exits", BuiltExecution.unclosed),
      testNode("closes", BuiltExecution.notRun),
      scopeNode("at the end of the year", BuiltExecution.notRun)(
        testNode("archives", BuiltExecution.notRun),
        testNode("prints", BuiltExecution.notRun)
      ),
      suiteNode("AuditSuite", BuiltExecution.notRun)(testNode("audits", BuiltExecution.notRun))
    )

  def runWhoseProcessDied(topLevelSuites: BuiltNode.Suite*): BuiltRun = builtRun(topLevelSuites, ending = None, workerWroteResult = Some(false))

  /** What never started is not run because it could not start. */
  def stateAfterTheProcessDied: ConsolidatedTestResultState = stateOfEndedSamplesAfter(runWhoseProcessDied(ledgerSuiteWith(BuiltExecution.unclosed)))

  /** What never started is not run because the run stopped. */
  def stateAfterTheRunStopped: ConsolidatedTestResultState =
    stateOfEndedSamplesAfter(runEndedAs(RunOutcome.Stopped)(ledgerSuiteWith(BuiltExecution())).copy(workerWroteResult = Some(true)))

  /** Neither the run nor the module ended. */
  def stateWhereTheConsolidationEndedFirst: ConsolidatedTestResultState = {
    val consolidation = started()
    builtRun(Vector(ledgerSuiteWith(BuiltExecution.unclosed)), ending = None, ends = false).addedTo(consolidation.module(samples))
    consolidation.endInto()
  }

  private def stateOfEndedSamplesAfter(run: BuiltRun): ConsolidatedTestResultState = {
    val consolidation = started()
    val module = consolidation.module(samples)
    module.start()
    module.addTestClasses(testClasses)
    run.copy(assigned = testClasses).addedTo(module)
    module.workersEnded(halted = false)
    module.end()
    consolidation.endInto()
  }
}
