package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.testresults.state.NodeResultState.{ AbortCause, NotRunReason }
import org.scalatest.events.RunOutcome

/**
 * What is known of a registered suite, scope or test that has no closing event.
 *
 * @param ignoredWithoutEvent true if it is a test that its structure marks as ignored and that has no event
 * @param ran                 true if an event reports it or a node below it, or if it is the suite of a test class that
 *                            its run ran. A suite that did not start because its run had halted on a failure ran only if
 *                            one of its own tests ran.
 * @param belowAbortedSuite   true if a suite above it reported that it aborted
 * @param topLevelSuite       the top-level suite that contains it, or that it is
 */
private[state] final case class NodeWithoutClosingEvent(
  ignoredWithoutEvent: Boolean,
  ran: Boolean,
  belowAbortedSuite: Boolean,
  topLevelSuite: TopLevelSuiteInRun
) {

  /** Empty if the node's run is still open, unless the node is an ignored test. */
  def outcome: Option[NodeResultState] =
    if (ignoredWithoutEvent)
      Some(NodeResultState.Ignored)
    else if (topLevelSuite.runStatus == RunStatus.Open)
      None
    else if (ran)
      Some(NodeResultState.Aborted(AbortCause.Incomplete))
    else
      Some(outcomeOfNodeThatNeverRan)

  private def outcomeOfNodeThatNeverRan: NodeResultState =
    if (topLevelSuite.runHaltedBeforeItEnded && !belowAbortedSuite)
      NodeResultState.NotRun(NotRunReason.HaltOnFailure)
    else if (belowAbortedSuite || topLevelSuite.wasCutShort)
      NodeResultState.NotRun(NotRunReason.CouldNotStart)
    else if (topLevelSuite.runStoppedDuringItsTestClassOrBeforeItEnded)
      NodeResultState.NotRun(NotRunReason.RunStopped)
    else
      NodeResultState.Aborted(AbortCause.NotRun)
}

/**
 * How far a run got with one execution of a top-level suite.
 *
 * @param ended                  true if the suite has a closing event
 * @param isOfLastTestClass      true if the suite was built from the last test class that the run started on
 * @param runHaltedBeforeItEnded true if the run halted on a failure before the suite ended
 * @param runEnding              how the run reported that it ended. Empty if it did not report it.
 */
private[state] final case class TopLevelSuiteInRun(
  ended: Boolean,
  isOfLastTestClass: Boolean,
  runHaltedBeforeItEnded: Boolean,
  runStatus: RunStatus,
  runEnding: Option[RunOutcome]
) {

  /** True if the suite had not ended, and its run has not ended or ended without reporting that it completed or stopped. */
  def wasCutShort: Boolean = !ended && (runStatus == RunStatus.NotEnded || !(runCompleted || runStopped))

  def runStoppedDuringItsTestClassOrBeforeItEnded: Boolean = runStopped && (isOfLastTestClass || !ended)

  private def runCompleted: Boolean = runEnding.contains(RunOutcome.Completed)

  private def runStopped: Boolean = runEnding.contains(RunOutcome.Stopped)
}
