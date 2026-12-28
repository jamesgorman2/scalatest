package org.scalatest.consolidation.testresults.state

import java.time.Duration
import java.time.Instant
import org.scalatest.consolidation.testresults.state.NodeResultState.{ AbortCause, NotRunReason }
import org.scalatest.events.Location
import org.scalatest.events.NodeId
import org.scalatest.events.NodePlace
import org.scalatest.events.SeeStackDepthException
import org.scalatest.events.StructureNode
import org.scalatest.events.SuiteId
import org.scalatest.events.TestEvent
import org.scalatest.events.TestName

private[state] enum RunStatus {
  case Open
  case Ended

  /** The run's module or the consolidation ended before the run did. */
  case NotEnded
}

/** @param hasNodeNotClosed true where a suite, scope or test of the run is aborted with cause `NoClosingEvent` */
private[state] final case class RunSuites(suites: Vector[SuiteState], hasNodeNotClosed: Boolean)

private[state] object RunSuites {

  def of(events: RunEventState, status: RunStatus): RunSuites = new RunSuitesBuilder(events, status).runSuites
}

private final case class AttributionKey(suiteId: SuiteId, testName: TestName)

private final case class Subtree(started: Boolean, testsBelow: Vector[NodeId]) {

  def isAttributed(isAttributedTest: NodeId => Boolean): Boolean = !started && testsBelow.nonEmpty && testsBelow.forall(isAttributedTest)
}

private final case class OrderedChildren(inDeclaredOrder: Vector[StructureNode], unplacedSuites: Vector[StructureNode])

private final case class BuiltNode[+A <: ExecutionNode](node: A, index: Option[ExecutionIndex], hasNodeNotClosed: Boolean)

/**
 * What the suites above a node decide about its outcome.
 *
 * @param aborted                the `SuiteAborted` of the nearest suite above the node to report one
 * @param topLevelOpenWhenHalted true where the run halted on a failure before the node's top-level suite had ended
 */
private final case class SuitesAround(aborted: Option[TestEvent.SuiteAborted], topLevelOpenWhenHalted: Boolean) {

  def notRunReason: NotRunReason = if (topLevelOpenWhenHalted && aborted.isEmpty) NotRunReason.HaltOnFailure else NotRunReason.Other
}

private final case class ExecutedNode(
  execution: Option[RecordedExecution],
  outcome: Option[NodeResultState],
  abortedAt: Option[Instant],
  children: Vector[BuiltNode[ExecutionNode]]
) {

  def opening: Option[NodeEvent] = execution.flatMap(_.opening)

  def closing: Option[NodeEvent] = execution.flatMap(_.closing)

  def duration: TimeRange = TimeRange(opening.map(_.at), closing.map(_.at).orElse(abortedAt))

  def threadName: Option[String] = opening.orElse(closing).map(_.threadName)

  def hasNodeNotClosed: Boolean = isNotClosed || children.exists(_.hasNodeNotClosed)

  def messages: Vector[ExecutionMessage] =
    execution.fold(Vector.empty[ExecutionMessage])(_.messages.map(received => ExecutionMessage(received.message, childrenBefore(received))))

  private def isNotClosed: Boolean =
    outcome match {
      case Some(NodeResultState.Aborted(AbortCause.NoClosingEvent)) => true
      case _                                                        => false
    }

  private def childrenBefore(received: ReceivedMessage): Int =
    children.lastIndexWhere(child => child.index.exists(index => received.childrenStarted.contains(ExecutionOfNode(child.node.path, index)))) + 1
}

private final class RunSuitesBuilder(events: RunEventState, status: RunStatus) {

  private val structure = events.structure
  private val executions = events.executions
  private val childrenByParent = structure.values.toVector.groupBy(_.parentId)
  private val orderFirstHeld = structure.keysIterator.zipWithIndex.toMap
  private val keysOfTestsThatRan = executions.nodes.flatMap(RunSuitesBuilder.attributionKeyOf).toSet
  private val topLevelNodes = childrenByParent.getOrElse(None, Vector.empty)
  private val subtrees = topLevelNodes.flatMap(withDescendantsChildrenFirst).foldLeft(Map.empty[NodeId, Subtree])(withSubtreeOf)

  def runSuites: RunSuites = {
    val topLevelSuites = topLevelNodes.filterNot(isAttributed).collect { case suite: StructureNode.Suite => suite }
    val suites = inNameAndStartOrder(topLevelSuites.flatMap(suite => executionIndexesOf(suite.id).map(topLevelSuiteNode(suite, _))))
    RunSuites(suites.map(_.node), suites.exists(_.hasNodeNotClosed))
  }

  private def topLevelSuiteNode(suite: StructureNode.Suite, index: Option[ExecutionIndex]): BuiltNode[SuiteState] =
    suiteNode(suite, index, SuitesAround(aborted = None, topLevelOpenWhenHalted = isOpenWhenHalted(suite.id, index)))

  private def isOpenWhenHalted(topLevelSuite: NodeId, index: Option[ExecutionIndex]): Boolean =
    events.haltedOnFailure.exists(halted => index.forall(executionIndex => !halted.endedTopLevelSuites.contains(ExecutionOfNode(topLevelSuite, executionIndex))))

  private def childrenOf(id: NodeId): Vector[StructureNode] = childrenByParent.getOrElse(Some(id), Vector.empty)

  private def withDescendantsChildrenFirst(node: StructureNode): Vector[StructureNode] =
    childrenOf(node.id).flatMap(withDescendantsChildrenFirst) :+ node

  private def withSubtreeOf(subtreesBelow: Map[NodeId, Subtree], node: StructureNode): Map[NodeId, Subtree] = {
    val children = childrenOf(node.id)
    val started = executions.contains(node.id) || children.exists(child => subtreesBelow(child.id).started)
    val testsBelow = children.flatMap {
      case test: StructureNode.Test => Vector(test.id)
      case suiteOrScope             => subtreesBelow(suiteOrScope.id).testsBelow
    }
    subtreesBelow.updated(node.id, Subtree(started, testsBelow))
  }

  private def isAttributedTest(id: NodeId): Boolean =
    !executions.contains(id) && RunSuitesBuilder.attributionKeyOf(id).exists(keysOfTestsThatRan)

  private def isAttributed(node: StructureNode): Boolean =
    node match {
      case test: StructureNode.Test => isAttributedTest(test.id)
      case suiteOrScope             => subtrees(suiteOrScope.id).isAttributed(isAttributedTest)
    }

  private def shownChildrenOf(id: NodeId): OrderedChildren = orderedChildren(id, childrenOf(id).filterNot(isAttributed))

  private def orderedChildren(parent: NodeId, children: Vector[StructureNode]): OrderedChildren = {
    val scopesAndTests = children.filter(child => NodeKind.of(child).isScopeOrTest).sortBy(child => (child.declaredPosition, isDropped(child)))
    val suites = children.collect { case suite: StructureNode.Suite => suite }
    val (placedSuites, suitesWithoutPosition) = suites.partition(_.position.nonEmpty)
    val (furtherRunsOfPlacedSuites, otherSuites) = suitesWithoutPosition.partition(suite => placedSuites.exists(_.suiteId == suite.suiteId))
    val firstScopeOrTest = events.firstScopeOrTestPosition.get(parent)
    val (suitesBefore, suitesAfter) =
      placedSuites.sortBy(_.position).partition(suite => firstScopeOrTest.exists(first => suite.position.exists(_ < first)))
    OrderedChildren(furtherRunsOfPlacedSuites.foldLeft(suitesBefore ++ scopesAndTests ++ suitesAfter)(RunSuitesBuilder.withAddedSuite), otherSuites)
  }

  private def isDropped(node: StructureNode): Boolean =
    NodeKind.of(node).isScopeOrTest &&
      !suiteOf(node).exists(suite => events.latestScopesAndTests.getOrElse(suite, Set.empty).contains(node.id))

  private def suiteOf(node: StructureNode): Option[NodeId] =
    node match {
      case suite: StructureNode.Suite => Some(suite.id)
      case scopeOrTest                => scopeOrTest.parentId.flatMap(structure.get).flatMap(suiteOf)
    }

  private def executionIndexesOf(id: NodeId): Vector[Option[ExecutionIndex]] = {
    val indexes = executions.of(id).map(_.index)
    if (indexes.isEmpty) Vector(None) else indexes.map(Some(_))
  }

  private def executionOf(id: NodeId, index: Option[ExecutionIndex]): Option[RecordedExecution] =
    index.flatMap(executionIndex => executions.get(ExecutionOfNode(id, executionIndex)))

  private def parentIndexOf(id: NodeId, index: Option[ExecutionIndex], parent: NodeId, parentsLatest: Option[ExecutionIndex]): Option[ExecutionIndex] =
    executionOf(id, index)
      .flatMap(_.parent)
      .filter(named => named.node == parent && executions.contains(named))
      .map(_.index)
      .orElse(parentsLatest)

  private def inNameAndStartOrder[A <: ExecutionNode](nodes: Vector[BuiltNode[A]]): Vector[BuiltNode[A]] =
    nodes.sortBy { built =>
      val startOrder = executionOf(built.node.path, built.index).map(_.startOrder)
      (built.node.name, startOrder.isEmpty, startOrder, orderFirstHeld(built.node.path))
    }

  private def nodesUnder(
    child: StructureNode,
    parent: NodeId,
    parentIndex: Option[ExecutionIndex],
    parentsLatest: Option[ExecutionIndex],
    suitesAround: SuitesAround
  ): Vector[BuiltNode[ExecutionNode]] = {
    val id = child.id
    val indexesHere = executionIndexesOf(id).filter(index => parentIndexOf(id, index, parent, parentsLatest) == parentIndex)
    indexesHere.map(nodeOf(child, _, suitesAround))
  }

  private def nodeOf(node: StructureNode, index: Option[ExecutionIndex], suitesAround: SuitesAround): BuiltNode[ExecutionNode] =
    node match {
      case suite: StructureNode.Suite => suiteNode(suite, index, suitesAround)
      case scope: StructureNode.Scope => scopeNode(scope, index, suitesAround)
      case test: StructureNode.Test   => testNode(test, index, suitesAround)
    }

  private def suiteNode(suite: StructureNode.Suite, index: Option[ExecutionIndex], suitesAround: SuitesAround): BuiltNode[SuiteState] = {
    val executed = executedNode(suite, index, suitesAround)
    val state = SuiteState(
      executed.duration,
      executed.outcome,
      suite.id,
      suite.name,
      executed.closing.flatMap(_.duration),
      executed.threadName,
      executed.messages,
      index.nonEmpty,
      executed.children.map(_.node),
      suite.suiteId,
      suite.className
    )
    BuiltNode(state, index, executed.hasNodeNotClosed)
  }

  private def scopeNode(scope: StructureNode.Scope, index: Option[ExecutionIndex], suitesAround: SuitesAround): BuiltNode[ScopeState] = {
    val executed = executedNode(scope, index, suitesAround)
    val children = executed.children.map(_.node).collect { case child: (ScopeState | TestState) => child }
    require(children.size == executed.children.size, s"a scope holds a suite: ${scope.id}")
    // A scope's closing event carries no duration.
    val reportedDuration = for (opening <- executed.opening; closing <- executed.closing) yield Duration.between(opening.at, closing.at)
    val state = ScopeState(
      executed.duration,
      executed.outcome,
      scope.id,
      scope.name,
      scope.label,
      reportedDuration,
      threadName = None,
      executed.messages,
      index.nonEmpty,
      children,
      RunSuitesBuilder.locationOf(executed.opening.toVector)
    )
    BuiltNode(state, index, executed.hasNodeNotClosed)
  }

  private def testNode(test: StructureNode.Test, index: Option[ExecutionIndex], suitesAround: SuitesAround): BuiltNode[TestState] = {
    val executed = executedNode(test, index, suitesAround)
    val suites = executed.children.map(_.node).collect { case suite: SuiteState => suite }
    require(suites.size == executed.children.size, s"a test holds a node that is not a suite: ${test.id}")
    val state = TestState(
      executed.duration,
      executed.outcome,
      test.id,
      test.name,
      test.label,
      executed.closing.flatMap(_.duration),
      executed.threadName,
      executed.messages,
      index.nonEmpty,
      suites,
      RunSuitesBuilder.locationOf((executed.opening ++ executed.closing).toVector)
    )
    BuiltNode(state, index, executed.hasNodeNotClosed)
  }

  private def executedNode(node: StructureNode, index: Option[ExecutionIndex], suitesAround: SuitesAround): ExecutedNode = {
    val id = node.id
    val execution = executionOf(id, index)
    // Only a suite's own `SuiteAborted` applies to the nodes below it. A test's execution can hold the `SuiteAborted` of
    // the `DistributedTestRunnerSuite` that ran it, which applies only to that test.
    val suitesAroundChildren = node match {
      case _: StructureNode.Suite => suitesAround.copy(aborted = execution.flatMap(_.suiteAborted).orElse(suitesAround.aborted))
      case _                      => suitesAround
    }
    val latest = executionIndexesOf(id).last
    val shownChildren = shownChildrenOf(id)
    def built(children: Vector[StructureNode]): Vector[BuiltNode[ExecutionNode]] =
      children.flatMap(nodesUnder(_, id, index, latest, suitesAroundChildren))
    val children = built(shownChildren.inDeclaredOrder) ++ inNameAndStartOrder(built(shownChildren.unplacedSuites))
    val started = (index.nonEmpty || children.exists(_.node.started)) && !isSuiteTheHaltKeptFromStarting(node, execution, children)
    val outcome = execution.flatMap(_.closingEvent) match {
      case Some(closing) => RunSuitesBuilder.outcomeCarriedBy(closing)
      case None          => outcomeWithoutClosingEvent(node, execution, started, suitesAround)
    }
    val abortedAt = outcome match {
      case Some(NodeResultState.Aborted(cause)) if cause.hasNoClosingEvent => abortTime(suitesAround)
      case _                                                               => None
    }
    ExecutedNode(execution, outcome, abortedAt, children)
  }

  /**
   * After the halt, the run can still record the results of a nested suite that never started, because ScalaTest had
   * already run its tests. Those results give each suite around it an execution, although that suite did not start.
   */
  private def isSuiteTheHaltKeptFromStarting(
    node: StructureNode,
    execution: Option[RecordedExecution],
    children: Vector[BuiltNode[ExecutionNode]]
  ): Boolean =
    node.isInstanceOf[StructureNode.Suite] &&
      execution.exists(recorded => events.haltedOnFailure.exists(_.isBefore(recorded)) && recorded.events.isEmpty && recorded.messages.isEmpty) &&
      !children.map(_.node).exists(child => NodeKind.of(child).isScopeOrTest && child.started)

  private def outcomeWithoutClosingEvent(
    node: StructureNode,
    execution: Option[RecordedExecution],
    started: Boolean,
    suitesAround: SuitesAround
  ): Option[NodeResultState] =
    node match {
      case test: StructureNode.Test if test.ignored && execution.isEmpty => Some(NodeResultState.Ignored)
      case _ =>
        status match {
          case RunStatus.Open     => None
          case RunStatus.NotEnded => Some(if (started) NodeResultState.Aborted(AbortCause.NotEnded) else NodeResultState.NotRun(suitesAround.notRunReason))
          case RunStatus.Ended    => Some(outcomeInEndedRun(node, execution, started, suitesAround))
        }
    }

  private def outcomeInEndedRun(
    node: StructureNode,
    execution: Option[RecordedExecution],
    started: Boolean,
    suitesAround: SuitesAround
  ): NodeResultState =
    (node, execution) match {
      case (_: StructureNode.Suite, _) if !started => NodeResultState.NotRun(suitesAround.notRunReason)
      case (_: StructureNode.Suite, _)             => NodeResultState.Aborted(abortCauseWithoutClosingEvent(node, execution, suitesAround))
      case (_, None)                               => NodeResultState.NotRun(suitesAround.notRunReason)
      case (_, Some(_))                            => NodeResultState.Aborted(abortCauseWithoutClosingEvent(node, execution, suitesAround))
    }

  private def abortCauseWithoutClosingEvent(
    node: StructureNode,
    execution: Option[RecordedExecution],
    suitesAround: SuitesAround
  ): AbortCause =
    if (suitesAround.aborted.nonEmpty)
      AbortCause.SuiteAbortedAround
    // A suite whose `run` was called directly reports neither an opening nor a closing event.
    else if (node.isInstanceOf[StructureNode.Suite] && execution.flatMap(_.opening).isEmpty)
      AbortCause.NeverOpened
    else
      AbortCause.NoClosingEvent

  private def abortTime(suitesAround: SuitesAround): Option[Instant] =
    suitesAround.aborted.map(_.timeStamp).orElse(events.abort.map(_.timeStamp)).map(Instant.ofEpochMilli)
}

private object RunSuitesBuilder {

  def attributionKeyOf(id: NodeId): Option[AttributionKey] =
    id.places.takeRight(2) match {
      case Vector(NodePlace.Suite(suiteId, _), NodePlace.Test(testName)) => Some(AttributionKey(suiteId, testName))
      case _                                                             => None
    }

  def withAddedSuite(siblings: Vector[StructureNode], added: StructureNode.Suite): Vector[StructureNode] = {
    val lastSharingSuiteId = siblings.lastIndexWhere {
      case sibling: StructureNode.Suite => sibling.suiteId == added.suiteId
      case _                            => false
    }
    if (lastSharingSuiteId < 0) siblings :+ added else siblings.patch(lastSharingSuiteId + 1, Vector(added), 0)
  }

  def locationOf(events: Vector[NodeEvent]): Option[Location] =
    events.flatMap(_.location).find(_ != SeeStackDepthException)

  def outcomeCarriedBy(closing: TestEvent.NodeClosing): Option[NodeResultState] =
    closing match {
      case _: TestEvent.TestSucceeded                            => Some(NodeResultState.Succeeded)
      case failed: TestEvent.TestFailed                          => Some(NodeResultState.Failed(failed.message, failed.throwable, failed.analysis))
      case _: TestEvent.TestIgnored                              => Some(NodeResultState.Ignored)
      case _: (TestEvent.TestPending | TestEvent.ScopePending)   => Some(NodeResultState.Pending)
      case canceled: TestEvent.TestCanceled                      => Some(NodeResultState.Canceled(canceled.message, canceled.throwable))
      case aborted: TestEvent.SuiteAborted                       => Some(NodeResultState.Aborted(AbortCause.Reported(Some(aborted.message), aborted.throwable)))
      case _: (TestEvent.SuiteCompleted | TestEvent.ScopeClosed) => None
    }
}
