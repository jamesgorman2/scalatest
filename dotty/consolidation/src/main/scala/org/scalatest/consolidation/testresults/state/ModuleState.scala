package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.NodeOutcome.AbortCause

/**
 * The state of one module at one moment.
 *
 * @param runs                    the module's runs, ordered by fork group, then by worker index. Runs without a worker
 *                                come first, and runs that tie keep the order in which they were added.
 *
 * @param consolidationEndedFirst true where the consolidation ended before the module did
 */
final case class ModuleState private[consolidation](
  duration:                TimeRange,
  attachments:             Attachments,
  name:                    ModuleName,
  runs:                    Vector[RunState],
  noTestsMatched:          Boolean,
  consolidationEndedFirst: Boolean
) extends Node with Completable {

  def hasTestResult: Boolean = runs.exists(_.hasTestResult)

  def outcome: Option[NodeOutcome] =
    if (consolidationEndedFirst)
      Some(NodeOutcome.Aborted(AbortCause.NotEnded))
    else if (attachments.failures.nonEmpty)
      Some(NodeOutcome.Aborted(AbortCause.FailureAttached))
    else
      Option.when(noTestsMatched)(NodeOutcome.NoTestsMatched)

  def failed: Boolean = outcome.exists(_.isFailing) || runs.exists(_.failed)

  /** Once it has ended, nothing more can be added to the module. */
  def complete: Boolean = duration.endedAt.nonEmpty
}
