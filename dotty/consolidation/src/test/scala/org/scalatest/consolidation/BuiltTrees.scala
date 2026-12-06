package org.scalatest.consolidation

import java.time.Duration
import java.time.Instant
import org.scalatest.events.DecodedEvent
import org.scalatest.events.DecodedThrowable
import org.scalatest.events.Location
import org.scalatest.events.NodeId
import org.scalatest.events.RunOutcome
import org.scalatest.events.StructureNode
import org.scalatest.events.SuiteId
import org.scalatest.events.TestClassName
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestName
import org.scalatest.events.TestRunBuilder
import org.scalatest.events.TestRunPart

/** A node's execution before its node is placed: placing the node assembles it with the node's children. */
private[consolidation] final case class BuiltExecution(
  outcome: Option[NodeOutcome] = None,
  index: Option[ExecutionIndex] = Some(ExecutionIndex(1)),
  ending: Option[FailureEnding] = None,
  opening: Option[NodeEvent] = None,
  closing: Option[NodeEvent] = None,
  abortedAt: Option[Instant] = None,
  abortsACompletedRun: Boolean = false,
  messages: Vector[PlacedMessage] = Vector.empty
) {

  def assembledWith(children: Vector[AssembledNode]): AssembledExecution =
    AssembledExecution(index, outcome, ending, opening, closing, abortedAt, abortsACompletedRun, messages, children)

  def withMessages(provided: ProvidedMessage*): BuiltExecution = copy(messages = provided.toVector.map(PlacedMessage(_, childrenBefore = 0)))

  def openedAt(millis: Long, location: Option[Location] = None, threadName: String = TestRunBuilder.defaultThreadName): BuiltExecution =
    copy(opening = Some(BuiltExecution.nodeEventAt(millis, duration = None, location, threadName)))

  def closedAt(
    millis: Long,
    durationMillis: Option[Long] = None,
    location: Option[Location] = None,
    threadName: String = TestRunBuilder.defaultThreadName
  ): BuiltExecution =
    copy(closing = Some(BuiltExecution.nodeEventAt(millis, durationMillis.map(Duration.ofMillis), location, threadName)))

  def closedWithoutDurationAt(millis: Long, threadName: String = TestRunBuilder.defaultThreadName): BuiltExecution =
    closedAt(millis, threadName = threadName)

  def closedAfter(durationMillis: Long): BuiltExecution = closedAt(0L, Some(durationMillis))

  def withFailureRelinked(relink: DecodedThrowable => DecodedThrowable): BuiltExecution =
    copy(ending = ending.map {
      case failed: FailureEnding.TestFailed => failed.copy(throwable = failed.throwable.map(relink))
      case other => other
    })
}

private[consolidation] object BuiltExecution {

  def endedAs(outcome: NodeOutcome): BuiltExecution = BuiltExecution(outcome = Some(outcome))

  def neverStartedAs(outcome: NodeOutcome): BuiltExecution = BuiltExecution(outcome = Some(outcome), index = None)

  val notRun: BuiltExecution = neverStartedAs(NodeOutcome.NotRun)

  val succeeded: BuiltExecution = endedAs(NodeOutcome.Succeeded)

  val succeededOnSecondExecution: BuiltExecution = succeeded.copy(index = Some(ExecutionIndex(2)))

  val ignored: BuiltExecution = neverStartedAs(NodeOutcome.Ignored)

  val pending: BuiltExecution = endedAs(NodeOutcome.Pending)

  val aborted: BuiltExecution = endedAs(NodeOutcome.Aborted)

  private def nodeEventAt(millis: Long, duration: Option[Duration], location: Option[Location], threadName: String): NodeEvent =
    NodeEvent(Instant.ofEpochMilli(millis), duration, location, threadName)
}

/** A node of a built tree before it is placed: placing it gives it, and each node below it, a `NodeId` and a position. */
private[consolidation] enum BuiltNode {
  case Suite(name: String, className: TestClassName, execution: BuiltExecution, children: Vector[BuiltNode])
  case Scope(name: String, label: String, execution: BuiltExecution, children: Vector[BuiltNode])
  case Test(name: String, label: String, ignored: Boolean, execution: BuiltExecution, suitesRan: Vector[BuiltNode.Suite] = Vector.empty)

  private def placedUnder(parent: BuiltNode.Parent, placement: BuiltNode.Placement): AssembledNode =
    this match {
      case suite: Suite =>
        suite.placedAs(NodeId.nestedSuite(parent.id, suite.suiteId, placement.index), Some(parent.id), Some(placement.position))
      case scope: Scope => {
        val id = NodeId.scope(parent.id, scope.name, placement.index)
        val structure = StructureNode.Scope(id, parent.id, placement.position, scope.name, scope.label)
        AssembledNode(structure, scope.execution.assembledWith(parent.scopeBelow(id, scope.name).placed(scope.children)))
      }
      case test: Test => {
        val id = NodeId.test(parent.suite, TestName((parent.scopeNames :+ test.name).mkString(" ")))
        val structure = StructureNode.Test(id, parent.id, placement.position, test.name, test.label, test.ignored)
        AssembledNode(structure, test.execution.assembledWith(parent.testBelow(id).placed(test.suitesRan)))
      }
    }

  private def sharesSuiteIdOrScopeNameWith(sibling: BuiltNode): Boolean =
    (this, sibling) match {
      case (suite: Suite, other: Suite) => other.suiteId == suite.suiteId
      case (scope: Scope, other: Scope) => other.name == scope.name
      case _ => false
    }
}

private[consolidation] object BuiltNode {

  private final case class Parent(id: NodeId, suite: NodeId, scopeNames: Vector[String]) {

    def placed(children: Vector[BuiltNode]): Vector[AssembledNode] =
      placedInOrder(children)((child, placement) => child.placedUnder(this, placement))

    def scopeBelow(scope: NodeId, scopeName: String): Parent = Parent(scope, suite, scopeNames :+ scopeName)

    def testBelow(test: NodeId): Parent = copy(id = test)
  }

  def placedAtTopLevel(suites: Vector[Suite]): Vector[AssembledNode] =
    placedInOrder(suites)((suite, placement) => suite.placedAs(NodeId.topLevelSuite(suite.suiteId, placement.index), parent = None, position = None))

  // A sibling's position and NodeId index, as the emitter numbers them: the position counts every earlier sibling, and
  // the index counts the earlier siblings that share its suite ID or scope name.
  private final case class Placement(position: Int, index: Int)

  private def placedInOrder[N <: BuiltNode](siblings: Vector[N])(place: (N, Placement) => AssembledNode): Vector[AssembledNode] =
    siblings.zipWithIndex.map((sibling, position) => place(sibling, placementAt(position, siblings)))

  private def placementAt(position: Int, siblings: Vector[BuiltNode]): Placement = {
    val earlierSiblings = siblings.take(position)
    Placement(position, index = earlierSiblings.count(siblings(position).sharesSuiteIdOrScopeNameWith))
  }

  extension (suite: Suite) {

    private def suiteId: SuiteId = SuiteId(suite.className.value)

    private def placedAs(id: NodeId, parent: Option[NodeId], position: Option[Int]): AssembledNode = {
      val structure = StructureNode.Suite(id, parent, position, suite.name, suite.suiteId, suite.className)
      AssembledNode(structure, suite.execution.assembledWith(Parent(id, id, Vector.empty).placed(suite.children)))
    }
  }
}

/**
 * Builds `AssembledNode` trees, `AssembledRun`s and `ConsolidatedRoot`s in code, with no event fed. Every value has a
 * default, so a test states only what it asserts on:
 *
 *  - A suite's class is `samples.<name>`.
 *  - A suite's suite ID is its class.
 *  - A scope's label is its name.
 *  - A test's label is `- <name>`.
 *
 * Change any other field of a `BuiltNode` with `copy`.
 */
private[consolidation] trait BuiltTrees {

  val module: ModuleName = ModuleName("core.test")

  val buildTool: BuildTool = BuildTool("Mill", "1.3.1")

  def at(millis: Long): Instant = Instant.ofEpochMilli(millis)

  def timesBetween(startedAt: Instant, endedAt: Instant): TimeRange = TimeRange(Some(startedAt), Some(endedAt))

  def suiteNode(name: String, execution: BuiltExecution = BuiltExecution())(children: BuiltNode*): BuiltNode.Suite =
    BuiltNode.Suite(name, TestClassName(s"samples.$name"), execution, children.toVector)

  def scopeNode(name: String, execution: BuiltExecution = BuiltExecution())(children: BuiltNode*): BuiltNode.Scope =
    BuiltNode.Scope(name, name, execution, children.toVector)

  def testNode(name: String, execution: BuiltExecution = BuiltExecution()): BuiltNode.Test = labelledTestNode(name, s"- $name", execution)

  def labelledTestNode(name: String, label: String, execution: BuiltExecution = BuiltExecution()): BuiltNode.Test =
    BuiltNode.Test(name, label, ignored = false, execution)

  def testNodeRunning(name: String, execution: BuiltExecution = BuiltExecution())(suites: BuiltNode.Suite*): BuiltNode.Test =
    testNode(name, execution).copy(suitesRan = suites.toVector)

  /**
   * An execution ended by a `TestFailed`, `TestCanceled` or `SuiteAborted`, written as an `EventNotation` event
   * without a node prefix, such as `TestFailed(message: "boom")`. Its outcome is the one the event gives.
   */
  def endedByFailure(event: String): BuiltExecution = {
    val ending = decodedEventWritten(event) match {
      case failure: DecodedEvent.NodeFailure => FailureEnding.of(failure)
      case _ => throw new IllegalArgumentException(s"$event is not a TestFailed, TestCanceled or SuiteAborted")
    }
    val outcome = ending match {
      case _: FailureEnding.TestFailed => NodeOutcome.Failed
      case _: FailureEnding.TestCanceled => NodeOutcome.Canceled
      case _: FailureEnding.SuiteAborted => NodeOutcome.Aborted
    }
    BuiltExecution(outcome = Some(outcome), ending = Some(ending))
  }

  def abortedByRuntimeException(message: String): BuiltExecution =
    endedByFailure(s"""SuiteAborted(throwable: java.lang.RuntimeException "$message")""")

  /** A message written as an `EventNotation` event without a node prefix, such as `InfoProvided(message: "hi")`. */
  def providedMessage(event: String): ProvidedMessage =
    decodedEventWritten(event) match {
      case message: DecodedEvent.Message => ProvidedMessage.of(message)
      case _ => throw new IllegalArgumentException(s"$event is not a message")
    }

  /** A `RunAborted` written as an `EventNotation` event without a node prefix. */
  def runAbortedBy(event: String): DecodedEvent.RunAborted =
    decodedEventWritten(event) match {
      case aborted: DecodedEvent.RunAborted => aborted
      case _ => throw new IllegalArgumentException(s"$event is not a RunAborted")
    }

  def providedInfo(text: String): ProvidedMessage = providedMessage(s"""InfoProvided(message: "$text")""")

  def providedMarkup(text: String): ProvidedMessage = providedMessage(s"""MarkupProvided(text: "$text")""")

  def providedNote(text: String): ProvidedMessage = providedMessage(s"""NoteProvided(message: "$text")""")

  def providedAlert(text: String): ProvidedMessage = providedMessage(s"""AlertProvided(message: "$text")""")

  def runClosingAfter(durationMillis: Long): RunClosing = RunClosing(Instant.EPOCH, Some(Duration.ofMillis(durationMillis)), summary = None)

  def stdout(line: String): RunOutput = RunOutput.Captured(CapturedLine.Stdout(line))

  def stderr(line: String): RunOutput = RunOutput.Captured(CapturedLine.Stderr(line))

  def runMessage(event: String): RunOutput = RunOutput.Message(providedMessage(event))

  private def decodedEventWritten(event: String): DecodedEvent =
    TestRunBuilder.build(TestRunPart.Events(s"run: $event")).events.map(_.event) match {
      case Vector(TestEventLogEvent.ScalaTestEvent(_, decoded)) => decoded
      case events => throw new IllegalArgumentException(s"$event is not one event: $events")
    }

  def assembledTopLevelSuites(suites: BuiltNode.Suite*): Vector[AssembledNode] = BuiltNode.placedAtTopLevel(suites.toVector)

  def assembledEventStream(
    topLevelSuites: Seq[BuiltNode.Suite] = Vector.empty,
    recordedOutcome: Option[RunOutcome] = Some(RunOutcome.Completed),
    starting: Option[DecodedEvent.RunStarting] = None,
    discovery: Option[RunDiscovery] = None,
    closing: Option[RunClosing] = None,
    abort: Option[DecodedEvent.RunAborted] = None,
    ended: Boolean = true,
    workerEndedWithoutResult: Boolean = false
  ): AssembledEventStream = {
    val suites = assembledTopLevelSuites(topLevelSuites*)
    val suiteClasses = suites.flatMap(_.withDescendants).map(_.node).collect { case suite: StructureNode.Suite => suite.className }.toSet
    AssembledEventStream(starting, discovery, closing, recordedOutcome, abort, suiteClasses, suites, ended, workerEndedWithoutResult)
  }

  def assembledRun(
    eventStream: AssembledEventStream = assembledEventStream(),
    worker: Option[Worker] = None,
    output: Vector[RunOutput] = Vector.empty,
    assignedTestClasses: Vector[TestClassName] = Vector.empty,
    module: ModuleName = this.module
  ): AssembledRun =
    AssembledRun(module, worker, eventStream, output, assignedTestClasses)

  def runHolding(topLevelSuites: BuiltNode.Suite*): AssembledRun = runEndedAs(RunOutcome.Completed)(topLevelSuites*)

  def runHoldingSuitesNamed(suiteNames: String*): AssembledRun = runHolding(suiteNames.map(suiteNode(_)())*)

  def runEndedAs(outcome: RunOutcome)(topLevelSuites: BuiltNode.Suite*): AssembledRun =
    assembledRun(assembledEventStream(topLevelSuites, recordedOutcome = Some(outcome)))

  /** A module that carries `outcome`, whatever is attached to it. Each run takes the outcome and reason its event stream gives. */
  def consolidatedModule(
    runs: Seq[AssembledRun] = Vector(assembledRun()),
    name: ModuleName = module,
    outcome: Option[NodeOutcome] = None,
    times: TimeRange = TimeRange.unmeasured,
    attachments: Attachments = Attachments.none
  ): ConsolidatedModule =
    ConsolidatedModule.of(name, outcome, times, runs, attachments)

  /** A root that carries `outcome`, whatever is attached to it. */
  def consolidatedRoot(
    modules: Seq[ConsolidatedModule] = Vector(consolidatedModule()),
    outcome: Option[NodeOutcome] = None,
    times: TimeRange = TimeRange.unmeasured,
    attachments: Attachments = Attachments.none,
    moduleSelectors: Seq[ModuleSelector] = Vector.empty,
    buildTool: BuildTool = this.buildTool
  ): ConsolidatedRoot =
    new ConsolidatedRoot(buildTool, moduleSelectors, outcome, times, modules.toVector, attachments)

  def rootOfRuns(runs: AssembledRun*): ConsolidatedRoot = consolidatedRoot(Vector(consolidatedModule(runs)))

  /**
   * A module that carries `outcome`, whatever is attached to it. Its runs are numbered from 1 in the order given. Each
   * run carries the outcome paired with it and `reason`, whatever its event stream gives.
   */
  def moduleOfRunsCarrying(
    runs: Seq[(Option[NodeOutcome], AssembledRun)],
    outcome: Option[NodeOutcome] = None,
    attachments: Attachments = Attachments.none,
    reason: Option[RunAbortReason] = None
  ): ConsolidatedModule = {
    val numberedRuns = runs.toVector.zipWithIndex.map { case ((runOutcome, run), index) => ConsolidatedRun(RunNumber(index + 1), runOutcome, reason, run) }
    new ConsolidatedModule(module, outcome, TimeRange.unmeasured, numberedRuns, attachments)
  }

  def rootOfRunsCarrying(runs: (Option[NodeOutcome], AssembledRun)*): ConsolidatedRoot = consolidatedRoot(Vector(moduleOfRunsCarrying(runs)))

  /** A root whose one module holds `run` as run 1. The run carries `outcome` and `reason`, whatever its event stream gives. */
  def rootOfRunCarrying(outcome: Option[NodeOutcome], run: AssembledRun, reason: Option[RunAbortReason] = None): ConsolidatedRoot =
    consolidatedRoot(Vector(moduleOfRunsCarrying(Vector(outcome -> run), reason = reason)))
}
