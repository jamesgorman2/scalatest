package org.scalatest.consolidation.testresults.state

import java.time.Instant
import scala.collection.immutable.SortedMap
import scala.collection.immutable.VectorMap
import org.scalatest.events.TestEvent
import org.scalatest.events.NodeExecution
import org.scalatest.events.NodeId
import org.scalatest.events.RunOutcome
import org.scalatest.events.StructureNode
import org.scalatest.events.TestClassName
import org.scalatest.events.TestEventLogEvent

/**
 * A run's event stream, folded in the order its events arrived.
 *
 * @param structure                the structure nodes, in the order in which they were first added
 * @param childIds                 the IDs of each node's children
 * @param latestScopesAndTests     the IDs of each suite's scopes and tests, from the latest structure that lists them
 * @param firstScopeOrTestPosition the declared position of each suite's first scope or test
 * @param executions               the executions of each node
 * @param nextStartOrder           the start order of the next execution or test class to start
 * @param starting                 the run's first `RunStarting` event
 * @param discoveryStarting        the run's first `DiscoveryStarting` event
 * @param discoveryCompleted       the run's first `DiscoveryCompleted` event
 * @param closing                  the run's first closing
 * @param abort                    the run's first `RunAborted` event
 * @param outcome                  the outcome of the run's first `RunEnded` event
 * @param reportedTestResult       true if an event reported a test result
 * @param testClassesStarted       the test classes that the run started on, in the order of its events. A class that it
 *                                 started on more than once is in the list each time.
 */
private[state] final case class RunEventState(
  structure: VectorMap[NodeId, StructureNode],
  childIds: Map[NodeId, Set[NodeId]],
  latestScopesAndTests: Map[NodeId, Set[NodeId]],
  firstScopeOrTestPosition: Map[NodeId, Int],
  executions: RecordedExecutions,
  nextStartOrder: StartOrder,
  starting: Option[TestEvent.RunStarting],
  discoveryStarting: Option[TestEvent.DiscoveryStarting],
  discoveryCompleted: Option[TestEvent.DiscoveryCompleted],
  closing: Option[RunClosing],
  abort: Option[TestEvent.RunAborted],
  outcome: Option[RunOutcome],
  reportedTestResult: Boolean,
  progressWhenHalted: Option[ProgressWhenHalted],
  testClassesStarted: Vector[StartedTestClass],
  testClassesNotRun: Set[TestClassName]
) {

  def add(event: TestEventLogEvent): RunEventState =
    withEvent(event).copy(reportedTestResult = reportedTestResult || RunEventState.reportsTestResult(event))

  def startedAt: Option[Instant] = starting.map(started => Instant.ofEpochMilli(started.timeStamp))

  // A hand-written event stream can contain a `RunEnded` event without the closing event that a run writes before it.
  def ending: Option[RunOutcome] = closing.map(_.outcome).orElse(outcome)

  /** The class of each suite, and the test class that each top-level suite was built from, which differs for a wrapper suite. */
  def testClassesReportedAsSuites: Set[TestClassName] =
    structure.values.collect { case suite: StructureNode.Suite => suite.testClass.toSet + suite.className }.flatten.toSet

  /** The test classes that the run started on, and those that the result of its worker names. */
  def testClassesRanWith(workerResult: WorkerResultTests): Set[TestClassName] = testClassesStarted.map(_.className).toSet ++ workerResult.testClasses

  private def withEvent(event: TestEventLogEvent): RunEventState =
    event match {
      case TestEventLogEvent.Structure(nodes) =>
        withStructure(nodes)
      case TestEventLogEvent.ScalaTestEvent(Some(nodeExecution), decoded) =>
        withNodeEvent(nodeExecution, decoded)
      case TestEventLogEvent.ScalaTestEvent(None, decoded) =>
        withRunEvent(decoded)
      // The first keeps a failed run failed, whatever a later one reports.
      case TestEventLogEvent.RunEnded(runOutcome) =>
        copy(outcome = outcome.orElse(Some(runOutcome)))
      case TestEventLogEvent.HaltedOnFailure =>
        copy(progressWhenHalted = progressWhenHalted.orElse(Some(ProgressWhenHalted(endedTopLevelSuites, nextStartOrder))))
      case TestEventLogEvent.TestClassNotRun(className) =>
        copy(testClassesNotRun = testClassesNotRun + className)
      case TestEventLogEvent.TestClassStarting(className) =>
        copy(testClassesStarted = testClassesStarted :+ StartedTestClass(className, nextStartOrder), nextStartOrder = nextStartOrder.next)
      case _: TestEventLogEvent.RunStarted =>
        this
    }

  private def endedTopLevelSuites: Set[ExecutionOfNode] =
    structure.values.filter(_.parentId.isEmpty).flatMap(suite => endedExecutionsOf(suite.id)).toSet

  private def endedExecutionsOf(id: NodeId): Vector[ExecutionOfNode] =
    executions.of(id).filter(_.closingEvent.nonEmpty).map(execution => ExecutionOfNode(id, execution.index))

  private def withStructure(nodes: IndexedSeq[StructureNode]): RunEventState = {
    val suites = nodes.collect { case suite: StructureNode.Suite => suite.id }
    val suiteOfNode = nodes.foldLeft(Map.empty[NodeId, NodeId])(RunEventState.withSuiteOf)
    val scopesAndTests = nodes.filter(node => NodeKind.of(node).isScopeOrTest)
    val positionsByParent = scopesAndTests.groupMap(_.parentId)(_.declaredPosition)
    val scopesAndTestsBySuite = scopesAndTests.groupMap(node => suiteOfNode.get(node.id))(_.id)
    def firstPositionIn(suite: NodeId): Option[(NodeId, Int)] =
      positionsByParent.get(Some(suite)).flatMap(_.flatten.minOption).map(suite -> _)
    def latestOf(suite: NodeId): (NodeId, Set[NodeId]) = suite -> scopesAndTestsBySuite.getOrElse(Some(suite), Vector.empty).toSet
    nodes.foldLeft(this)(_.withNode(_)).copy(
      // Every structure numbers a suite's scopes and tests from the same first position.
      firstScopeOrTestPosition = firstScopeOrTestPosition ++ suites.filterNot(firstScopeOrTestPosition.contains).flatMap(firstPositionIn),
      // Each structure lists all of its suites' scopes and tests, so the latest list replaces any earlier one.
      latestScopesAndTests = latestScopesAndTests ++ suites.map(latestOf)
    )
  }

  private def withNode(node: StructureNode): RunEventState = {
    val id = node.id
    val previousParent = structure.get(id).flatMap(_.parentId)
    val withoutPreviousParent = previousParent.fold(childIds)(parent => childIds.updatedWith(parent)(_.map(_ - id)))
    copy(
      structure = structure.updated(id, node),
      childIds = node.parentId.fold(withoutPreviousParent)(parent => withoutPreviousParent.updatedWith(parent)(ids => Some(ids.getOrElse(Set.empty) + id)))
    )
  }

  private def withRunEvent(event: TestEvent): RunEventState =
    event match {
      case started: TestEvent.RunStarting                      =>
        copy(starting = starting.orElse(Some(started)))
      case started: TestEvent.DiscoveryStarting                =>
        copy(discoveryStarting = discoveryStarting.orElse(Some(started)))
      case completed: TestEvent.DiscoveryCompleted             =>
        copy(discoveryCompleted = discoveryCompleted.orElse(Some(completed)))
      case aborted: TestEvent.RunAborted                       =>
        copy(abort = abort.orElse(Some(aborted))).closedBy(aborted)
      case closed: TestEvent.RunClosing                        =>
        closedBy(closed)
      // A run's messages are its output, not part of its event stream.
      case _: TestEvent.Message                                =>
        this
      // A `DiscoverySuite`'s events arrive here: the emitter assigns them to the run, not to a node.
      case _: TestEvent.NodeOpening | _: TestEvent.NodeClosing =>
        this
    }

  private def closedBy(event: TestEvent.RunClosing): RunEventState = copy(closing = closing.orElse(Some(RunClosing.of(event))))

  private def withNodeEvent(nodeExecution: NodeExecution, event: TestEvent): RunEventState =
    withExecutionPath(nodeExecution).withEventIn(ExecutionOfNode(nodeExecution.node, ExecutionIndex(nodeExecution.executionIndex)), event)

  private def withEventIn(executionOfNode: ExecutionOfNode, event: TestEvent): RunEventState = {
    val execution = executions(executionOfNode)
    val updated = event match {
      case message: TestEvent.Message                                                                                            =>
        execution.added(ReceivedMessage(Message.of(message), childrenStartedIn(executionOfNode)))
      case nodeEvent: (TestEvent.NodeOpening | TestEvent.NodeClosing)                                                            =>
        execution.added(nodeEvent)
      case _: TestEvent.RunStarting | _: TestEvent.DiscoveryStarting | _: TestEvent.DiscoveryCompleted | _: TestEvent.RunClosing =>
        execution
    }
    copy(executions = executions.updated(executionOfNode, updated))
  }

  private def withExecutionPath(nodeExecution: NodeExecution): RunEventState = {
    val nodesUp = Iterator.unfold(Option(nodeExecution.node))(_.map(node => (node, structure.get(node).flatMap(_.parentId)))).toVector
    val executionsUp = nodesUp.zip(nodeExecution.executionPath.reverse).map((node, index) => ExecutionOfNode(node, ExecutionIndex(index)))
    val parentsUp = executionsUp.drop(1).map(Some(_)) :+ None
    val executionsTopDown = executionsUp.zip(parentsUp).reverse
    executionsTopDown.foldLeft(this) { case (recorded, (execution, parent)) => recorded.withExecutionStarted(execution, parent) }
  }

  private def withExecutionStarted(execution: ExecutionOfNode, parent: Option[ExecutionOfNode]): RunEventState = {
    if (executions.contains(execution)) {
      this
    } else {
      val started = RecordedExecution(execution.index, nextStartOrder, parent, Vector.empty, Vector.empty)
      copy(executions = executions.updated(execution, started), nextStartOrder = nextStartOrder.next)
    }
  }

  private def childrenStartedIn(parent: ExecutionOfNode): Set[ExecutionOfNode] =
    childIds.getOrElse(parent.node, Set.empty).flatMap(child => executionsIn(parent, child))

  private def executionsIn(parent: ExecutionOfNode, child: NodeId): Vector[ExecutionOfNode] =
    executions.of(child).filter(_.parent.contains(parent)).map(execution => ExecutionOfNode(child, execution.index))
}

private[state] object RunEventState {

  val empty: RunEventState =
    RunEventState(
      VectorMap.empty,
      Map.empty,
      Map.empty,
      Map.empty,
      RecordedExecutions.none,
      StartOrder.first,
      None,
      None,
      None,
      None,
      None,
      None,
      reportedTestResult = false,
      progressWhenHalted = None,
      testClassesStarted = Vector.empty,
      testClassesNotRun = Set.empty
    )

  private def reportsTestResult(event: TestEventLogEvent): Boolean =
    event match {
      case TestEventLogEvent.ScalaTestEvent(_, _: (TestEvent.NodeFailure | TestEvent.TestSucceeded | TestEvent.TestIgnored | TestEvent.TestPending)) => true
      case _                                                                                                                                         => false
    }

  private def withSuiteOf(suiteOfNode: Map[NodeId, NodeId], node: StructureNode): Map[NodeId, NodeId] =
    node match {
      case suite: StructureNode.Suite => suiteOfNode.updated(suite.id, suite.id)
      case scopeOrTest => scopeOrTest.parentId.flatMap(suiteOfNode.get).fold(suiteOfNode)(suiteOfNode.updated(scopeOrTest.id, _))
    }
}

/** @param startOrder the test class's place in the order in which the run's test classes and executions started */
private[state] final case class StartedTestClass(className: TestClassName, startOrder: StartOrder)

private[state] final case class ExecutionOfNode(node: NodeId, index: ExecutionIndex)

private[state] final case class ProgressWhenHalted(endedTopLevelSuites: Set[ExecutionOfNode], nextStartOrder: StartOrder) {

  def isBefore(execution: RecordedExecution): Boolean = StartOrder.ordering.gteq(execution.startOrder, nextStartOrder)
}

private[state] final case class RecordedExecutions(byNode: Map[NodeId, SortedMap[ExecutionIndex, RecordedExecution]]) {

  def nodes: Iterator[NodeId] = byNode.keysIterator

  def contains(id: NodeId): Boolean = byNode.contains(id)

  def contains(execution: ExecutionOfNode): Boolean = byNode.get(execution.node).exists(_.contains(execution.index))

  def of(id: NodeId): Vector[RecordedExecution] = byNode.get(id).fold(Vector.empty[RecordedExecution])(_.values.toVector)

  def get(execution: ExecutionOfNode): Option[RecordedExecution] = byNode.get(execution.node).flatMap(_.get(execution.index))

  def apply(execution: ExecutionOfNode): RecordedExecution = byNode(execution.node)(execution.index)

  def updated(execution: ExecutionOfNode, recorded: RecordedExecution): RecordedExecutions = {
    val executionsOfNode = byNode.getOrElse(execution.node, SortedMap.empty[ExecutionIndex, RecordedExecution])
    RecordedExecutions(byNode.updated(execution.node, executionsOfNode.updated(execution.index, recorded)))
  }
}

private[state] object RecordedExecutions {

  val none: RecordedExecutions = RecordedExecutions(Map.empty)
}

private[state] final case class ReceivedMessage(message: Message, childrenStarted: Set[ExecutionOfNode])

private[state] final case class RecordedExecution(
  index: ExecutionIndex,
  startOrder: StartOrder,
  parent: Option[ExecutionOfNode],
  events: Vector[TestEvent.NodeOpening | TestEvent.NodeClosing],
  messages: Vector[ReceivedMessage]
) {

  def added(event: TestEvent.NodeOpening | TestEvent.NodeClosing): RecordedExecution = copy(events = events :+ event)

  def added(message: ReceivedMessage): RecordedExecution = copy(messages = messages :+ message)

  def suiteAborted: Option[TestEvent.SuiteAborted] = events.collectFirst { case aborted: TestEvent.SuiteAborted => aborted }

  def closingEvent: Option[TestEvent.NodeClosing] =
    // The `SuiteAborted` of the `DistributedTestRunnerSuite` that ran a test ends that test, even when the test's own
    // closing event came first.
    suiteAborted.orElse(events.collectFirst { case closing: TestEvent.NodeClosing => closing })

  def opening: Option[NodeEvent] = events.collectFirst { case opening: TestEvent.NodeOpening => NodeEvent.of(opening) }

  def closing: Option[NodeEvent] = closingEvent.map(NodeEvent.of)
}
