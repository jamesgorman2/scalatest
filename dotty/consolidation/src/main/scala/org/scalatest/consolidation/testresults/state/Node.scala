package org.scalatest.consolidation.testresults.state

trait Node {
  def duration: TimeRange

  def outcome: Option[NodeResultState]

  /**
   * True where an event reported a test result in the node or below it: a test as succeeded, failed, ignored, pending
   * or canceled, or a suite as aborted. A test its structure marks ignored, with no event, is `Ignored` but is not a
   * test result.
   */
  def hasTestResult: Boolean

  def failed: Boolean
}
