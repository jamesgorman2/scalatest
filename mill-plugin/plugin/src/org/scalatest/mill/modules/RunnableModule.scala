package org.scalatest.mill.modules

import mill.api.Task
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.mill.workers.HaltOnFirstFailure

/** A selected module whose check found that its tests can run. */
private[mill] trait RunnableModule {

  def name: ModuleName

  /** The module's own tasks, as in [[SelectedModule.tasks]]. */
  def tasks: Seq[Task[?]]

  /** The folder that contains the files of the module's test workers and the queues of its fork groups. */
  def moduleDirectory: os.Path

  /**
   * Returns a new task that runs the module's tests. The task fails if the module fails.
   *
   * If `scalatest/test` halts before the tests start, the task does not start them. The task succeeds, and the module ends
   * as not run. There are two exceptions:
   *
   *  - If the module has a failure of its own, the module ends as failed, and the task fails.
   *  - If `scalatest/test` halts during the module's test discovery, and the module has no test class to run, the module
   *    ends as if `scalatest/test` had not halted. Either its outcome is "no tests matched", or it fails because it
   *    returned no tests.
   *
   * If `scalatest/test` halts after the tests start, the task does not start any more test workers. It records a test class
   * as not run in either of these cases:
   *
   *  - No test worker is known to have taken the test class.
   *  - Every test worker that is known to have taken the test class recorded it as not run.
   *
   * If the task cannot read which test classes the workers took, it does not record any as not run, and the module fails.
   *
   * If a test class is recorded as not run, the module does not fail because it returned no tests. Its outcome is also
   * not "no tests matched".
   *
   * @param consolidation      receives the module's results
   * @param haltOnFirstFailure halts `scalatest/test` if the module fails. The task also uses it to check if
   *                           `scalatest/test` has already halted.
   */
  def testRun(consolidation: ConsolidatedTestResultStateBuilder, haltOnFirstFailure: HaltOnFirstFailure): Task[Unit]
}
