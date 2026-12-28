package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.NodeResultState.{ AbortCause, NotRunReason }
import org.scalatest.events.TestClassName

/** A test class that no run of its module ran. */
final case class TestClassNotRun private[consolidation](className: TestClassName, reason: NotRunReason) {

  def outcome: NodeResultState = NodeResultState.NotRun(reason)

  def failed: Boolean = outcome.isFailing
}

/**
 * The state of one module's result at one moment.
 *
 * @param runs                    the module's runs, ordered by fork group, then by worker index. Runs without a worker
 *                                come first, and runs that tie keep the order in which they were added.
 *
 * @param testClassesNotRun       the module's test classes recorded as not run, ordered by class name
 * @param endedAsNotRun           true where the module ended without starting, because of a failure elsewhere
 * @param consolidationEndedFirst true where the consolidation ended before the module did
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

  /** Once it has ended, nothing more can be added to the module. */
  def complete: Boolean = duration.endedAt.nonEmpty
}
