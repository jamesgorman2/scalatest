package org.scalatest.mill.modules

import mill.api.Task
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.mill.workers.FirstFailureHalt

/** A selected module whose check found that its tests can run. */
private[mill] trait RunnableModule {

  def name: ModuleName

  /** The module's own tasks, as in [[SelectedModule.tasks]]. */
  def tasks: Seq[Task[?]]

  /** The module directory. It holds the files of the module's test workers and the queues of its fork groups. */
  def moduleDirectory: os.Path

  /**
   * Give a new task that runs the module's tests, and fails where they fail. Where `scalatest/test` has halted before the
   * tests start, the task starts none of them. It then ends the module as not run, and succeeds, except that:
   *
   *  - a module that has a failure of its own ends as failed, and the task fails;
   *  - where `scalatest/test` halts during the module's test discovery, a module that has no test class to run ends as if
   *    `scalatest/test` had not halted: with the outcome no tests matched, or as failed because no tests returned.
   *
   * Where `scalatest/test` halts after the tests start, the task starts no further test worker. It records a test class as
   * not run where no test worker is known to have taken it, or where every test worker known to have taken it recorded
   * it as not run. Where it cannot read which test classes the workers took, it records none, and the module fails. A
   * module that has a test class recorded as not run neither fails for returning no tests nor has the outcome no tests
   * matched.
   *
   * @param consolidation    the consolidation that takes the module's results
   * @param firstFailureHalt halts `scalatest/test` at a failure of the module, and tells the module if `scalatest/test`
   *                         has already halted
   */
  def testRun(consolidation: ConsolidatedTestResultStateBuilder, firstFailureHalt: FirstFailureHalt): Task[Unit]
}
