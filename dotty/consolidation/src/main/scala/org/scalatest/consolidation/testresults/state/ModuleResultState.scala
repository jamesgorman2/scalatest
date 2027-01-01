package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.NodeResultState.{ AbortCause, NotRunReason }
import org.scalatest.events.TestClassName

final case class TestClassNotRun private[consolidation](className: TestClassName, reason: NotRunReason) {

  def outcome: NodeResultState = NodeResultState.NotRun(reason)

  def failed: Boolean = outcome.isFailing
}

/**
 * The result of one module at one moment.
 *
 * @param duration            when the module started, and when it ended. A module that did not start has no start time.
 * @param attachments         the captured output and the failures that belong to the module but not to one of its runs. If
 *                            a failure names test classes that may not have run, because an assignment is unknown, it is
 *                            last.
 * @param runs                the module's runs, ordered by fork group and then by worker index. Runs without a worker come
 *                            first. Runs in the same position keep the order in which they were added.
 * @param testClassesAreKnown true once the module's planned test classes have been added, even if there are none. Stays
 *                            true after the module ends.
 * @param waitingTestClasses  the module's planned test classes that no run has started on or reported as a suite, ordered
 *                            by class name. Empty once the module's test workers, the module or the consolidation have
 *                            ended.
 * @param testClassesNotRun   the module's planned test classes whose outcome is not run, ordered by class name. Empty
 *                            until the module's test workers, the module or the consolidation have ended.
 * @param endedAsNotRun       true if the module ended without starting, because of a failure elsewhere
 * @param noTestsMatched      true if the filter arguments left the module without a test result
 */
final case class ModuleResultState private[consolidation](
  duration:                TimeRange,
  attachments:             Attachments,
  name:                    ModuleName,
  runs:                    Vector[RunResultState],
  testClassesAreKnown:     Boolean,
  waitingTestClasses:      Vector[TestClassName],
  testClassesNotRun:       Vector[TestClassNotRun],
  endedAsNotRun:           Boolean,
  noTestsMatched:          Boolean,
  consolidationEndedFirst: Boolean
) extends Node with Completable {

  def hasTestResult: Boolean = runs.exists(_.hasTestResult)

  def outcome: Option[NodeResultState] =
    if (consolidationEndedFirst)
      Some(NodeResultState.Aborted(AbortCause.NotEnded))
    else if (attachments.failures.nonEmpty)
      Some(NodeResultState.Aborted(AbortCause.FailureAttached))
    else if (endedAsNotRun)
      Some(NodeResultState.NotRun(NotRunReason.HaltOnFailure))
    else
      Option.when(noTestsMatched)(NodeResultState.NoTestsMatched)

  def failed: Boolean = outcome.exists(_.isFailing) || runs.exists(_.failed)

  def complete: Boolean = duration.endedAt.nonEmpty

  /**
   * True once nothing more can be recorded in the module. A module that was open when the consolidation ended is not
   * `complete`, because it has no end time.
   */
  private[consolidation] def isFinal: Boolean = complete || consolidationEndedFirst
}
