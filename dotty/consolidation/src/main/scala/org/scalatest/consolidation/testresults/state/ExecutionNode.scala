package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.events.{ Location, NodeId, SuiteId, TestClassName }

import java.time.Duration

sealed trait ExecutionNode extends Node {
  /** Several ExecutionNode instances may share a path */
  def path: NodeId

  def name: String

  def reportedDuration: Option[Duration]

  /** The thread its opening event, or else its closing event, names. None for a scope. */
  def threadName: Option[String]

  def messages: Vector[ExecutionMessage]

  /**
   * True where the node, or a node below it, was executed. Also true where the node is shown for a test class that the
   * run ran but did not report as a top-level suite. If the run's test event log is lost, also true where the node is,
   * or contains, a test that is not ignored and that the worker's result names. Any other node that was planned but
   * never executed has not started.
   */
  def started: Boolean

  def children: Vector[ExecutionNode]

  // Lazy, so that it is computed once rather than once for each ancestor.
  lazy val failed: Boolean = outcome.exists(_.isFailing) || children.exists(_.failed)

  def isCollapsed: Boolean = outcome.exists(_.isAbortedOrNotRun) && !children.exists(_.started)
}

private object ExecutionNode {

  def isTestResult(outcome: NodeResultState): Boolean =
    outcome match {
      case NodeResultState.Succeeded | NodeResultState.Ignored | NodeResultState.Pending => true
      case _: (NodeResultState.Failed | NodeResultState.Canceled)                        => true
      case NodeResultState.Aborted(_: AbortCause.Reported)                               => true
      case _: (NodeResultState.Aborted | NodeResultState.NotRun)                         => false
      case NodeResultState.Stopped                                                       => false
      case NodeResultState.NoTestsMatched                                                => false
    }
}

final case class SuiteState private[consolidation](
  duration:             TimeRange,
  outcome:              Option[NodeResultState],
  path:                 NodeId,
  name:                 String,
  reportedDuration:     Option[Duration],
  threadName:           Option[String],
  messages:             Vector[ExecutionMessage],
  private val _started: Boolean,
  children:             Vector[ExecutionNode],
  suiteId:              SuiteId,
  className:            TestClassName
) extends ExecutionNode {

  lazy val started: Boolean = _started || children.exists(_.started)

  def hasTestResult: Boolean = outcome.exists(ExecutionNode.isTestResult) || children.exists(_.hasTestResult)
}

/**
 * @param label the text the scope's output line shows, as its structure gives
 */
final case class ScopeState private[consolidation](
  duration:             TimeRange,
  outcome:              Option[NodeResultState],
  path:                 NodeId,
  name:                 String,
  label:                String,
  reportedDuration:     Option[Duration],
  threadName:           Option[String],
  messages:             Vector[ExecutionMessage],
  private val _started: Boolean,
  children:             Vector[ScopeState | TestState],
  location:             Option[Location]
) extends ExecutionNode {

  lazy val started: Boolean = _started || children.exists(_.started)

  def hasTestResult: Boolean = children.exists(_.hasTestResult)
}

/**
 * @param label the text the test's output line shows, as its structure gives
 */
final case class TestState private[consolidation](
  duration:             TimeRange,
  outcome:              Option[NodeResultState],
  path:                 NodeId,
  name:                 String,
  label:                String,
  reportedDuration:     Option[Duration],
  threadName:           Option[String],
  messages:             Vector[ExecutionMessage],
  private val _started: Boolean,
  children:             Vector[SuiteState],
  location:             Option[Location]
) extends ExecutionNode {

  lazy val started: Boolean = _started || children.exists(_.started)

  // Every event about a test executes it, so a test that has not been executed has no reported outcome: where it has
  // one, its structure marks it ignored.
  def hasTestResult: Boolean = (_started && outcome.exists(ExecutionNode.isTestResult)) || children.exists(_.hasTestResult)
}
