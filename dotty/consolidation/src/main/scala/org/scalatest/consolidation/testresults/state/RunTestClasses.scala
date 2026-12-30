package org.scalatest.consolidation.testresults.state

import org.scalatest.events.{ RunOutcome, TestClassName }

/**
 * What one run says of its module's test classes. A run keeps these facts after it drops its events.
 *
 * @param assigned          the test classes assigned to the run's worker
 * @param ran               the test classes that the run started on
 * @param reportedAsSuites  the test classes that the run reported as a suite, nested suites included, and those that its
 *                          top-level suites were built from
 * @param notRun            the test classes that the run did not start because it had halted on a failure
 * @param ending            how the run reported that it ended. Empty if the run has not ended, or did not report it.
 * @param workerWroteResult true if the run's worker wrote its result before it ended
 */
private[state] final case class RunTestClasses(
  assigned: Set[TestClassName],
  ran: Set[TestClassName],
  reportedAsSuites: Set[TestClassName],
  notRun: Set[TestClassName],
  ending: Option[RunOutcome],
  workerWroteResult: Boolean
) {

  def ranOrReported(testClass: TestClassName): Boolean = ran.contains(testClass) || reportedAsSuites.contains(testClass)

  def ranNoneOfAssigned: Boolean = assigned.nonEmpty && !assigned.exists(ranOrReported)

  def stopped: Boolean = ending.contains(RunOutcome.Stopped)

  /** True if the run reported that it completed or stopped, and its worker then wrote its result. */
  def endedNormally: Boolean = workerWroteResult && (stopped || ending.contains(RunOutcome.Completed))
}
