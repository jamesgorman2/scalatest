package org.scalatest.consolidation.testresults.state

import java.time.Duration
import java.time.Instant
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.events.Location
import org.scalatest.events.NodeId
import org.scalatest.events.NodePlace
import org.scalatest.events.SeeStackDepthException
import org.scalatest.events.StructureNode
import org.scalatest.events.SuiteId
import org.scalatest.events.TestClassName
import org.scalatest.events.TestEvent
import org.scalatest.events.TestName

private[state] enum RunStatus {
  case Open
  case Ended

  /** The run's module or the consolidation ended before the run did. */
  case NotEnded
}

/**
 * @param containsUnclosedNode true if a suite, scope or test ran, has no closing event and is not below a suite that
 *                             reported that it aborted. A suite that was never opened does not count.
 */
private[state] final case class RunSuites(suites: Vector[SuiteState], containsUnclosedNode: Boolean)

private[state] object RunSuites {

  def of(events: RunEventState, status: RunStatus, workerResult: WorkerResultTests): RunSuites =
    new RunSuitesBuilder(events, status, workerResult).runSuites
}

private final case class AttributionKey(suiteId: SuiteId, testName: TestName)

private final case class Subtree(ran: Boolean, testsBelow: Vector[NodeId]) {

  def isAttributed(isAttributedTest: NodeId => Boolean): Boolean = !ran && testsBelow.nonEmpty && testsBelow.forall(isAttributedTest)
}

private final case class OrderedChildren(inDeclaredOrder: Vector[StructureNode], unplacedSuites: Vector[StructureNode])

private final case class BuiltNode[+A <: ExecutionNode](
  node: A,
  index: Option[ExecutionIndex],
  startOrder: Option[StartOrder],
  containsUnclosedNode: Boolean
)

/** @param aborted the `SuiteAborted` event of the nearest outer suite that has one */
private final case class OuterSuites(aborted: Option[TestEvent.SuiteAborted], topLevelSuite: TopLevelSuiteInRun)

private final case class ExecutedNode(
  execution: Option[RecordedExecution],
  outcome: Option[NodeResultState],
  abortedAt: Option[Instant],
  isUnclosed: Boolean,
  children: Vector[BuiltNode[ExecutionNode]]
) {

  def opening: Option[NodeEvent] = execution.flatMap(_.opening)

  def closing: Option[NodeEvent] = execution.flatMap(_.closing)

  def duration: TimeRange = TimeRange(opening.map(_.at), closing.map(_.at).orElse(abortedAt))

  def startOrder: Option[StartOrder] = execution.map(_.startOrder)

  def threadName: Option[String] = opening.orElse(closing).map(_.threadName)

  def containsUnclosedNode: Boolean = isUnclosed || children.exists(_.containsUnclosedNode)

  def messages: Vector[ExecutionMessage] =
    execution.fold(Vector.empty[ExecutionMessage])(_.messages.map(received => ExecutionMessage(received.message, childrenBefore(received))))

  private def childrenBefore(received: ReceivedMessage): Int =
    children.lastIndexWhere(child => child.index.exists(index => received.childrenStarted.contains(ExecutionOfNode(child.node.path, index)))) + 1
}

private final class RunSuitesBuilder(events: RunEventState, status: RunStatus, workerResult: WorkerResultTests) {

  private val structure = events.structure
  private val executions = events.executions
  private val childrenByParent = structure.values.toVector.groupBy(_.parentId)
  private val orderFirstHeld = structure.keysIterator.zipWithIndex.toMap
  private val keysOfTestsThatRan = (executions.nodes ++ workerResult.tests).flatMap(RunSuitesBuilder.attributionKeyOf).toSet
  private val testClassesRan = events.testClassesRanWith(workerResult)
  private val topLevelNodes = childrenByParent.getOrElse(None, Vector.empty)
  private val subtrees = topLevelNodes.flatMap(withDescendantsChildrenFirst).foldLeft(Map.empty[NodeId, Subtree])(withSubtreeOf)

  def runSuites: RunSuites = {
    val topLevelSuites = topLevelNodes.filterNot(isAttributed).collect { case suite: StructureNode.Suite => suite }
    val suites = inNameAndStartOrder(
      topLevelSuites.flatMap(suite => executionIndexesOf(suite.id).map(topLevelSuiteNode(suite, _))) ++ testClassesWithoutSuite.map(testClassNode)
    )
    RunSuites(suites.map(_.node), suites.exists(_.containsUnclosedNode))
  }

  private def testClassesWithoutSuite: Set[TestClassName] =
    testClassesRan -- topLevelNodes.collect { case suite: StructureNode.Suite => suite.testClass }.flatten

  private def testClassNode(className: TestClassName): BuiltNode[SuiteState] = {
    val suiteId = SuiteId(className.value)
    val outcome = Option.when(status != RunStatus.Open)(NodeResultState.Aborted(AbortCause.Incomplete))
    val state = SuiteState(
      TimeRange(None, outcome.flatMap(_ => runAbortedAt)),
      outcome,
      NodeId.topLevelSuite(suiteId, index = 0),
      className.value,
      reportedDuration = None,
      threadName = None,
      messages = Vector.empty,
      _started = true,
      children = Vector.empty,
      suiteId,
      className
    )
    // A suite that was never opened does not abort a run that completed.
    BuiltNode(state, index = None, events.testClassesStarted.find(_.className == className).map(_.startOrder), containsUnclosedNode = false)
  }

  private def topLevelSuiteNode(suite: StructureNode.Suite, index: Option[ExecutionIndex]): BuiltNode[SuiteState] =
    suiteNode(suite, index, OuterSuites(aborted = None, topLevelSuiteInRun(suite, index)))

  private def topLevelSuiteInRun(suite: StructureNode.Suite, index: Option[ExecutionIndex]): TopLevelSuiteInRun =
    TopLevelSuiteInRun(
      ended = executionOf(suite.id, index).exists(_.closingEvent.nonEmpty),
      isOfLastTestClass = events.testClassesStarted.lastOption.exists(last => suite.testClass.contains(last.className)),
      runHaltedBeforeItEnded = runHaltedBeforeEndOf(suite.id, index),
      status,
      events.ending
    )

  private def runHaltedBeforeEndOf(topLevelSuite: NodeId, index: Option[ExecutionIndex]): Boolean =
    events.progressWhenHalted.exists(progress => index.forall(executionIndex => !progress.endedTopLevelSuites.contains(ExecutionOfNode(topLevelSuite, executionIndex))))

  private def childrenOf(id: NodeId): Vector[StructureNode] = childrenByParent.getOrElse(Some(id), Vector.empty)

  private def withDescendantsChildrenFirst(node: StructureNode): Vector[StructureNode] =
    childrenOf(node.id).flatMap(withDescendantsChildrenFirst) :+ node

  private def withSubtreeOf(subtreesBelow: Map[NodeId, Subtree], node: StructureNode): Map[NodeId, Subtree] = {
    val children = childrenOf(node.id)
    val ran = isReportedOrNamed(node.id) || isSuiteOfTestClassThatRan(node) || children.exists(child => subtreesBelow(child.id).ran)
    val testsBelow = children.flatMap {
      case test: StructureNode.Test => Vector(test.id)
      case suiteOrScope             => subtreesBelow(suiteOrScope.id).testsBelow
    }
    subtreesBelow.updated(node.id, Subtree(ran, testsBelow))
  }

  private def isReportedOrNamed(id: NodeId): Boolean = executions.contains(id) || workerResult.tests.contains(id)

  private def isSuiteOfTestClassThatRan(node: StructureNode): Boolean =
    node match {
      case suite: StructureNode.Suite =>
        // A suite without an execution, in a run that halted on a failure, did not start because the run had halted.
        suite.testClass.exists(testClassesRan.contains) && (events.progressWhenHalted.isEmpty || executions.contains(suite.id))
      case _: (StructureNode.Scope | StructureNode.Test) =>
        false
    }

  private def isAttributedTest(id: NodeId): Boolean =
    !isReportedOrNamed(id) && RunSuitesBuilder.attributionKeyOf(id).exists(keysOfTestsThatRan)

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
    // A test class that only the worker's result names has no start order, and no structure holds it.
    nodes.sortBy(built => (built.node.name, built.startOrder.isEmpty, built.startOrder, orderFirstHeld.getOrElse(built.node.path, orderFirstHeld.size)))

  private def nodesUnder(
    child: StructureNode,
    parent: NodeId,
    parentIndex: Option[ExecutionIndex],
    parentsLatest: Option[ExecutionIndex],
    outerSuites: OuterSuites
  ): Vector[BuiltNode[ExecutionNode]] = {
    val id = child.id
    val indexesHere = executionIndexesOf(id).filter(index => parentIndexOf(id, index, parent, parentsLatest) == parentIndex)
    indexesHere.map(nodeOf(child, _, outerSuites))
  }

  private def nodeOf(node: StructureNode, index: Option[ExecutionIndex], outerSuites: OuterSuites): BuiltNode[ExecutionNode] =
    node match {
      case suite: StructureNode.Suite => suiteNode(suite, index, outerSuites)
      case scope: StructureNode.Scope => scopeNode(scope, index, outerSuites)
      case test: StructureNode.Test   => testNode(test, index, outerSuites)
    }

  private def suiteNode(suite: StructureNode.Suite, index: Option[ExecutionIndex], outerSuites: OuterSuites): BuiltNode[SuiteState] = {
    val executed = executedNode(suite, index, outerSuites)
    val state = SuiteState(
      executed.duration,
      executed.outcome,
      suite.id,
      suite.name,
      executed.closing.flatMap(_.duration),
      executed.threadName,
      executed.messages,
      isReportedOrNamed(suite.id),
      executed.children.map(_.node),
      suite.suiteId,
      suite.className
    )
    BuiltNode(state, index, executed.startOrder, executed.containsUnclosedNode)
  }

  private def scopeNode(scope: StructureNode.Scope, index: Option[ExecutionIndex], outerSuites: OuterSuites): BuiltNode[ScopeState] = {
    val executed = executedNode(scope, index, outerSuites)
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
      isReportedOrNamed(scope.id),
      children,
      RunSuitesBuilder.locationOf(executed.opening.toVector)
    )
    BuiltNode(state, index, executed.startOrder, executed.containsUnclosedNode)
  }

  private def testNode(test: StructureNode.Test, index: Option[ExecutionIndex], outerSuites: OuterSuites): BuiltNode[TestState] = {
    val executed = executedNode(test, index, outerSuites)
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
      isReportedOrNamed(test.id),
      suites,
      RunSuitesBuilder.locationOf((executed.opening ++ executed.closing).toVector)
    )
    BuiltNode(state, index, executed.startOrder, executed.containsUnclosedNode)
  }

  private def executedNode(node: StructureNode, index: Option[ExecutionIndex], outerSuites: OuterSuites): ExecutedNode = {
    val id = node.id
    val execution = executionOf(id, index)
    // Only a suite's own `SuiteAborted` applies to the nodes below it. A test's execution can hold the `SuiteAborted` of
    // the `DistributedTestRunnerSuite` that ran it, which applies only to that test.
    val outerSuitesOfChildren = node match {
      case _: StructureNode.Suite => outerSuites.copy(aborted = execution.flatMap(_.suiteAborted).orElse(outerSuites.aborted))
      case _                      => outerSuites
    }
    val latest = executionIndexesOf(id).last
    val shownChildren = shownChildrenOf(id)
    def built(children: Vector[StructureNode]): Vector[BuiltNode[ExecutionNode]] =
      children.flatMap(nodesUnder(_, id, index, latest, outerSuitesOfChildren))
    val children = built(shownChildren.inDeclaredOrder) ++ inNameAndStartOrder(built(shownChildren.unplacedSuites))
    val ran = (isReportedOrNamed(id) || isSuiteOfTestClassThatRan(node) || children.exists(_.node.started)) &&
      !isUnstartedSuiteOfHaltedRun(node, execution, children)
    val closingEvent = execution.flatMap(_.closingEvent)
    val outcome = closingEvent match {
      case Some(closing) => RunSuitesBuilder.outcomeCarriedBy(closing)
      case None          => NodeWithoutClosingEvent(isIgnoredWithoutEvent(node, execution), ran, outerSuites.aborted.nonEmpty, outerSuites.topLevelSuite).outcome
    }
    val abortedAt = outcome match {
      case Some(NodeResultState.Aborted(AbortCause.Incomplete)) => abortTime(outerSuites)
      case _                                                    => None
    }
    val isUnclosed = ran && closingEvent.isEmpty && outerSuites.aborted.isEmpty && !isUnopenedSuite(node, execution)
    ExecutedNode(execution, outcome, abortedAt, isUnclosed, children)
  }

  private def isIgnoredWithoutEvent(node: StructureNode, execution: Option[RecordedExecution]): Boolean =
    node match {
      case test: StructureNode.Test => test.ignored && execution.isEmpty
      case _                        => false
    }

  /** A suite whose `run` method was called directly does not report that it started or how it ended. */
  private def isUnopenedSuite(node: StructureNode, execution: Option[RecordedExecution]): Boolean =
    node.isInstanceOf[StructureNode.Suite] && execution.flatMap(_.opening).isEmpty

  /**
   * A suite can have an execution even if it did not start. ScalaTest runs the tests of a path trait early, so a run
   * can record the results of a nested path trait after it halts. Each outer suite of the path trait then has an
   * execution. If the test event log is then lost, the worker's result can name such a test where the outer suites have
   * no execution.
   */
  private def isUnstartedSuiteOfHaltedRun(
    node: StructureNode,
    execution: Option[RecordedExecution],
    children: Vector[BuiltNode[ExecutionNode]]
  ): Boolean =
    node.isInstanceOf[StructureNode.Suite] &&
      events.progressWhenHalted.exists { halted =>
        execution.forall(recorded => halted.isBefore(recorded) && recorded.events.isEmpty && recorded.messages.isEmpty)
      } &&
      !children.map(_.node).exists(child => NodeKind.of(child).isScopeOrTest && child.started)

  private def abortTime(outerSuites: OuterSuites): Option[Instant] =
    outerSuites.aborted.map(aborted => Instant.ofEpochMilli(aborted.timeStamp)).orElse(runAbortedAt)

  private def runAbortedAt: Option[Instant] = events.abort.map(aborted => Instant.ofEpochMilli(aborted.timeStamp))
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
