package org.scalatest.mill.modules

import mill.api.Task
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidationStateBuilder

/** A selected module whose check found that its tests can run. */
private[mill] trait RunnableModule {

  def name: ModuleName

  /** The module's own tasks, as in [[SelectedModule.tasks]]. */
  def tasks: Seq[Task[?]]

  /**
   * Give a new task that runs the module's tests, and fails where they fail. Where `scalatest/test` has halted before the
   * tests start, the task ends the module as not run, and succeeds.
   *
   * @param consolidation the consolidation that takes the module's results
   * @param hasHalted     whether `scalatest/test` has halted
   */
  def testRun(consolidation: ConsolidationStateBuilder, hasHalted: () => Boolean): Task[Unit]
}
