package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.NodeResultState.{ AbortCause, NotRunReason }
import org.scalatest.events.TestClassName

/** A module's test class that did not run. */
final case class TestClassNotRun private[consolidation](className: TestClassName, reason: NotRunReason) {

  def outcome: NodeResultState = NodeResultState.NotRun(reason)

  def failed: Boolean = outcome.isFailing
}

/**
 * The result of one module at one moment.
 *
 * @param duration                when the module started, and when it ended. A module that did not start has no start
 *                                time.
 * @param attachments             the captured output and the failures that belong to the module but not to one of its
 *                                runs
 * @param runs                    the module's runs, ordered by fork group and then by worker index. Runs without a
 *                                worker come first. Runs in the same position keep the order in which they were added.
 * @param testClassesNotRun       the module's test classes that did not run, ordered by class name
 * @param endedAsNotRun           true if the module ended without starting, because of a failure elsewhere
 * @param noTestsMatched          true if the filter arguments left the module without a test result
 * @param consolidationEndedFirst true if the consolidation ended before the module did
 */
final case class ModuleResultState private[consolidation](
  duration:                TimeRange,
  attachments:             Attachments,
  name:                    ModuleName,
  runs:                    Vector[RunResultState],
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

  /** True after the module has ended. Nothing more can be added to it. */
  def complete: Boolean = duration.endedAt.nonEmpty
}
