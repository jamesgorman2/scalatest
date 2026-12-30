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
   * If `scalatest/test` halts after the tests start, the task does not start any more test workers.
   *
   * Unless the module ends as not run, a planned test class that no run ran or reported as a suite is recorded as not run,
   * with the reason that applies. There are two exceptions:
   *
   *  - If every test worker that was assigned the test class completed its run, the test class is not recorded.
   *  - If the test classes assigned to a test worker cannot be read, and no test worker is known to have been assigned the
   *    test class, the module fails, and the failure names the test class.
   *
   * `ModuleResultStateBuilder.addTestClasses` says when this is decided.
   *
   * If a test class is recorded as not run, the module does not fail because it returned no tests. Its outcome is also
   * not "no tests matched".
   *
   * The module also fails if no test worker took a planned test class from Mill's test queue, nothing else in the module
   * failed, and `scalatest/test` had not halted. The failure names each such test class.
   */
  def testRun(consolidation: ConsolidatedTestResultStateBuilder, haltOnFirstFailure: HaltOnFirstFailure): Task[Unit]
}
