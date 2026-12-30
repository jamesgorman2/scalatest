package org.scalatest.consolidation

import scala.collection.mutable
import org.scalatest.consolidation.testresults.state.Attachments
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.consolidation.testresults.state.ModuleResultStateBuilder
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.consolidation.testresults.state.RunResultStateBuilder
import org.scalatest.consolidation.testresults.state.StateBuilders
import org.scalatest.events.BuiltRunItem
import org.scalatest.events.CapturedStream
import org.scalatest.events.LineInFile
import org.scalatest.events.Location
import org.scalatest.events.RunOutcome
import org.scalatest.events.SeeStackDepthException
import org.scalatest.events.TestClassName
import org.scalatest.events.TestEvent
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestRunBuilder
import org.scalatest.events.TestRunPart
import org.scalatest.events.TopOfClass
import org.scalatest.events.TopOfMethod

/** A message event written in event-log notation without a node prefix, such as `InfoProvided(message: "hi")`. */
private[consolidation] final case class BuiltMessage(event: String)

/** The fields of a node's opening or closing event that a test sets, written into the event's notation. */
private[consolidation] final case class BuiltEventFields(
  timeStamp: Option[Long] = None,
  duration: Option[Long] = None,
  location: Option[Location] = None,
  threadName: Option[String] = None
) {

  def writtenInto(event: String): String = {
    val fields =
      timeStamp.map(millis => s"timeStamp: $millis") ++
        duration.map(millis => s"duration: $millis") ++
        location.map(written => s"location: ${BuiltEventFields.notationOf(written)}") ++
        threadName.map(name => s"threadName: ${BuiltNotation.quoted(name)}")
    if (fields.isEmpty)
      event
    else if (event.endsWith(")"))
      event.dropRight(1) + ", " + fields.mkString(", ") + ")"
    else
      event + "(" + fields.mkString(", ") + ")"
  }
}

private[consolidation] object BuiltEventFields {

  private def notationOf(location: Location): String =
    location match {
      case SeeStackDepthException                      => "SeeStackDepthException"
      case TopOfClass(className)                       => s"TopOfClass(${BuiltNotation.quoted(className)})"
      case TopOfMethod(className, methodId)            => s"TopOfMethod(${BuiltNotation.quoted(className)}, ${BuiltNotation.quoted(methodId)})"
      case LineInFile(lineNumber, fileName, pathname) =>
        val writtenPathname = pathname.fold("None")(path => s"Some(${BuiltNotation.quoted(path)})")
        s"LineInFile($lineNumber, ${BuiltNotation.quoted(fileName)}, $writtenPathname)"
    }
}

/** How a node's execution closes. */
private[consolidation] enum BuiltClosing {

  /** With the closing event of a node that ran normally: `SuiteCompleted`, `ScopeClosed` or `TestSucceeded`. */
  case Usual

  /** With `ScopePending` or `TestPending`. */
  case Pending

  /** With the event written, in event-log notation without a node prefix, such as `TestFailed(message: "boom")`. */
  case By(event: String)

  /** With no closing event. */
  case Missing
}

/**
 * How a node of a built tree runs. A node that has not started has no event of its own.
 *
 * @param structureMarksIgnored true where the test's structure marks it ignored
 */
private[consolidation] final case class BuiltExecution(
  started: Boolean = true,
  closingEvent: BuiltClosing = BuiltClosing.Usual,
  opening: BuiltEventFields = BuiltEventFields(),
  closing: BuiltEventFields = BuiltEventFields(),
  messages: Vector[BuiltMessage] = Vector.empty,
  structureMarksIgnored: Boolean = false
) {

  def withMessages(provided: BuiltMessage*): BuiltExecution = copy(messages = provided.toVector)

  def openedAt(millis: Long, location: Option[Location] = None, threadName: String = TestRunBuilder.defaultThreadName): BuiltExecution =
    copy(opening = BuiltEventFields(Some(millis), None, location, Some(threadName)))

  def closedAt(
    millis: Long,
    durationMillis: Option[Long] = None,
    location: Option[Location] = None,
    threadName: String = TestRunBuilder.defaultThreadName
  ): BuiltExecution =
    copy(closing = BuiltEventFields(Some(millis), durationMillis, location, Some(threadName)))

  def closedWithoutDurationAt(millis: Long, threadName: String = TestRunBuilder.defaultThreadName): BuiltExecution =
    closedAt(millis, threadName = threadName)

  def closedAfter(durationMillis: Long): BuiltExecution = closedAt(0L, Some(durationMillis))
}

private[consolidation] object BuiltExecution {

  def endedBy(event: String): BuiltExecution = BuiltExecution(closingEvent = BuiltClosing.By(event))

  /** An execution whose closing event gives `outcome`. A suite, scope or test that is `Aborted` other than as reported has no
    * closing event, and has no event at all where its cause is `NotRun`. */
  def endedAs(outcome: NodeResultState): BuiltExecution =
    outcome match {
      case NodeResultState.Succeeded                                => succeeded
      case NodeResultState.Failed(message, _, _)                    => endedBy(s"TestFailed(message: ${BuiltNotation.quoted(message)})")
      case NodeResultState.Ignored                                  => endedBy("TestIgnored")
      case NodeResultState.Pending                                  => pending
      case NodeResultState.Canceled(message, _)                     => endedBy(s"TestCanceled(message: ${BuiltNotation.quoted(message)})")
      case NodeResultState.Aborted(AbortCause.Reported(message, _)) => endedBy(s"SuiteAborted(message: ${BuiltNotation.quoted(message.getOrElse(""))})")
      case NodeResultState.Aborted(AbortCause.NotRun)               => notRun
      case NodeResultState.Aborted(_)                               => unclosed
      case _: NodeResultState.NotRun                                => notRun
      case NodeResultState.Stopped                                  => throw new IllegalArgumentException("only a run can have the outcome stopped")
      case NodeResultState.NoTestsMatched                           => throw new IllegalArgumentException("only a module can have the outcome no tests matched")
    }

  val notRun: BuiltExecution = BuiltExecution(started = false)

  val succeeded: BuiltExecution = BuiltExecution()

  /** A test its structure marks ignored, with no event. */
  val ignored: BuiltExecution = BuiltExecution(started = false, structureMarksIgnored = true)

  val pending: BuiltExecution = BuiltExecution(closingEvent = BuiltClosing.Pending)

  /** Started, with no closing event. */
  val unclosed: BuiltExecution = BuiltExecution(closingEvent = BuiltClosing.Missing)
}

/** A node of a built tree. A suite's class is `samples.<name>`. */
private[consolidation] enum BuiltNode {
  case Suite(name: String, className: TestClassName, execution: BuiltExecution, children: Vector[BuiltNode])
  case Scope(name: String, label: String, execution: BuiltExecution, children: Vector[BuiltNode])
  case Test(name: String, label: String, ignored: Boolean, execution: BuiltExecution, suitesRan: Vector[BuiltNode.Suite] = Vector.empty)
}

private[consolidation] object BuiltNotation {

  def quoted(text: String): String = {
    val escaped = text.flatMap {
      case '\\'  => "\\\\"
      case '"'   => "\\\""
      case '\n'  => "\\n"
      case '\r'  => "\\r"
      case '\t'  => "\\t"
      case other => other.toString
    }
    "\"" + escaped + "\""
  }

  /** The structures and events of a run's top-level suites, in event-log notation. */
  def ofSuites(topLevelSuites: Vector[BuiltNode.Suite]): String = new SuitesNotation(topLevelSuites).notation
}

/** Writes built trees as the structures and events that a run of them reports. */
private final class SuitesNotation(topLevelSuites: Vector[BuiltNode.Suite]) {

  private val ordinals = mutable.Map.empty[(String, String), Int]
  private val references = mutable.Map.empty[BuiltNodeKey, String]
  private val structures = Vector.newBuilder[String]
  private val events = Vector.newBuilder[String]

  def notation: String = {
    topLevelSuites.foreach(suite => structureOf(suite, under = None))
    topLevelSuites.foreach(eventsOf)
    (structures.result() ++ events.result()).mkString("\n")
  }

  private def kindOf(node: BuiltNode): String =
    node match {
      case _: BuiltNode.Suite => "suite"
      case _: BuiltNode.Scope => "scope"
      case _: BuiltNode.Test  => "test"
    }

  private def nameOf(node: BuiltNode): String =
    node match {
      case suite: BuiltNode.Suite => suite.name
      case scope: BuiltNode.Scope => scope.name
      case test: BuiltNode.Test   => test.name
    }

  private def held(node: BuiltNode): Unit = {
    val key = (kindOf(node), nameOf(node))
    val ordinal = ordinals.getOrElse(key, 0) + 1
    ordinals(key) = ordinal
    references(BuiltNodeKey(node)) = s"${kindOf(node)} ${BuiltNotation.quoted(nameOf(node))} #$ordinal"
  }

  private def referenceOf(node: BuiltNode): String = references(BuiltNodeKey(node))

  private def structureOf(suite: BuiltNode.Suite, under: Option[String]): Unit = {
    val lines = Vector.newBuilder[String]
    val testsThatRanSuites = Vector.newBuilder[BuiltNode.Test]
    def lineOf(node: BuiltNode, depth: Int): Unit = {
      val indentation = "  " * depth
      held(node)
      node match {
        case nested: BuiltNode.Suite =>
          lines += s"${indentation}suite ${BuiltNotation.quoted(nested.name)}, class ${BuiltNotation.quoted(nested.className.value)}"
          nested.children.foreach(lineOf(_, depth + 1))
        case scope: BuiltNode.Scope =>
          lines += s"${indentation}scope ${BuiltNotation.quoted(scope.name)}, label ${BuiltNotation.quoted(scope.label)}"
          scope.children.foreach(lineOf(_, depth + 1))
        case test: BuiltNode.Test =>
          val ignored = if (test.ignored || test.execution.structureMarksIgnored) ", ignored" else ""
          lines += s"${indentation}test ${BuiltNotation.quoted(test.name)}, label ${BuiltNotation.quoted(test.label)}$ignored"
          if (test.suitesRan.nonEmpty) {
            testsThatRanSuites += test
          }
      }
    }
    lineOf(suite, 1)
    structures += (under.fold("structure")(parent => s"structure under $parent") +: lines.result()).mkString("\n")
    testsThatRanSuites.result().foreach(test => test.suitesRan.foreach(structureOf(_, Some(referenceOf(test)))))
  }

  private def eventsOf(node: BuiltNode): Unit = {
    val execution = node match {
      case suite: BuiltNode.Suite => suite.execution
      case scope: BuiltNode.Scope => scope.execution
      case test: BuiltNode.Test   => test.execution
    }
    val prefix = referenceOf(node) + ": "
    if (execution.started) {
      events += prefix + execution.opening.writtenInto(openingEventOf(node))
      execution.messages.foreach(message => events += prefix + message.event)
    }
    childrenOf(node).foreach(eventsOf)
    if (execution.started) {
      closingEventOf(node, execution.closingEvent).foreach(closing => events += prefix + execution.closing.writtenInto(closing))
    }
  }

  private def childrenOf(node: BuiltNode): Vector[BuiltNode] =
    node match {
      case suite: BuiltNode.Suite => suite.children
      case scope: BuiltNode.Scope => scope.children
      case test: BuiltNode.Test   => test.suitesRan
    }

  private def openingEventOf(node: BuiltNode): String =
    node match {
      case _: BuiltNode.Suite => "SuiteStarting"
      case _: BuiltNode.Scope => "ScopeOpened"
      case _: BuiltNode.Test  => "TestStarting"
    }

  private def closingEventOf(node: BuiltNode, closing: BuiltClosing): Option[String] =
    (node, closing) match {
      case (_, BuiltClosing.Missing)                => None
      case (_, BuiltClosing.By(event))              => Some(event)
      case (_: BuiltNode.Suite, BuiltClosing.Usual) => Some("SuiteCompleted")
      case (_: BuiltNode.Scope, BuiltClosing.Usual) => Some("ScopeClosed")
      case (_: BuiltNode.Test, BuiltClosing.Usual)  => Some("TestSucceeded")
      case (_: BuiltNode.Suite, BuiltClosing.Pending) => throw new IllegalArgumentException("a suite is never pending")
      case (_: BuiltNode.Scope, BuiltClosing.Pending) => Some("ScopePending")
      case (_: BuiltNode.Test, BuiltClosing.Pending)  => Some("TestPending")
    }
}

/** Identifies a node of a built tree by identity, since two nodes can be equal. */
private final class BuiltNodeKey(val node: BuiltNode) {

  override def equals(other: Any): Boolean =
    other match {
      case key: BuiltNodeKey => key.node eq node
      case _                 => false
    }

  override def hashCode: Int = System.identityHashCode(node)
}

/**
 * A run, written as the events and lines it reports and fed to a module's builder.
 *
 * @param starting the run's events fed before its suites', such as its `RunStarting`
 * @param output   the run's messages that belong to no node, and the lines captured from its processes, fed after its
 *                 suites' events in this order
 * @param closing  the run's events fed after its output, such as its `RunCompleted`
 * @param ending   how the run's `RunEnded`, fed last, records that it ended; no `RunEnded` where absent
 * @param failures the failures attached to the run, before it is ended
 * @param ends     true where the run is ended once fed
 */
private[consolidation] final case class BuiltRun(
  topLevelSuites: Vector[BuiltNode.Suite] = Vector.empty,
  starting: Vector[TestEvent] = Vector.empty,
  output: Vector[CapturedIO | BuiltMessage] = Vector.empty,
  closing: Vector[TestEvent] = Vector.empty,
  ending: Option[RunOutcome] = Some(RunOutcome.Completed),
  worker: Option[Worker] = None,
  assigned: Vector[TestClassName] = Vector.empty,
  workerEnded: Option[Boolean] = None,
  failures: Vector[String] = Vector.empty,
  ends: Boolean = true
) {

  def addedTo(module: ModuleResultStateBuilder): RunResultStateBuilder = {
    val run = module.addRun(worker)
    starting.foreach(event => run.add(BuiltRun.runEventOf(event)))
    RunWithStartReports.build(notationParts*).items.foreach {
      case BuiltRunItem.Event(built)               => run.add(RunEvent.of(built.event))
      case BuiltRunItem.CapturedLine(stream, line) => run.add(BuiltRun.capturedLineOf(stream, line))
    }
    closing.foreach(event => run.add(BuiltRun.runEventOf(event)))
    ending.foreach(outcome => run.add(RunEvent.of(TestEventLogEvent.RunEnded(outcome))))
    if (assigned.nonEmpty) {
      run.addAssigned(assigned)
    }
    workerEnded.foreach(run.workerEnded)
    failures.foreach(run.addFailure)
    if (ends) {
      run.end()
    }
    run
  }

  private def notationParts: Vector[TestRunPart] = {
    val outputParts = output.map {
      case CapturedIO.Stdout(text)  => TestRunPart.CapturedLine(CapturedStream.Stdout, text)
      case CapturedIO.Stderr(text)  => TestRunPart.CapturedLine(CapturedStream.Stderr, text)
      case BuiltMessage(event)      => TestRunPart.Events(s"run: $event")
    }
    TestRunPart.Events(BuiltNotation.ofSuites(topLevelSuites)) +: outputParts
  }
}

private[consolidation] object BuiltRun {

  def runEventOf(event: TestEvent): RunEvent = RunEvent.of(TestEventLogEvent.ScalaTestEvent(None, event))

  def capturedLineOf(stream: CapturedStream, line: String): CapturedIO =
    stream match {
      case CapturedStream.Stdout => CapturedIO.Stdout(line)
      case CapturedStream.Stderr => CapturedIO.Stderr(line)
    }
}

/**
 * A module, written to a consolidation's builder.
 *
 * @param startedAt where present, the time at which the module is started
 * @param endedAt   where present, the time at which the module is ended
 */
private[consolidation] final case class BuiltModule(
  name: ModuleName,
  runs: Vector[BuiltRun],
  attachments: Attachments,
  startedAt: Option[Long],
  endedAt: Option[Long]
)

/**
 * Builds trees, runs and modules in code, and writes them to a consolidation's builders as the events, lines and
 * failures that give them. Every value has a default, so a test states only what it asserts on:
 *
 *  - A suite's class is `samples.<name>`.
 *  - A scope's label is its name.
 *  - A test's label is `- <name>`.
 *  - A node closes as a node that ran normally does.
 *  - A run reports that it completed, and is ended.
 *  - A module and the consolidation are neither started nor ended, apart from the consolidation's start.
 *
 * Change any other field of a `BuiltNode` with `copy`.
 */
private[consolidation] trait BuiltTrees extends StateBuilders { this: org.scalatest.Assertions =>

  val module: ModuleName = core

  def stderr(text: String): CapturedIO = CapturedIO.Stderr(text)

  def suiteNode(name: String, execution: BuiltExecution = BuiltExecution())(children: BuiltNode*): BuiltNode.Suite =
    BuiltNode.Suite(name, TestClassName(s"samples.$name"), execution, children.toVector)

  def scopeNode(name: String, execution: BuiltExecution = BuiltExecution())(children: BuiltNode*): BuiltNode.Scope =
    BuiltNode.Scope(name, name, execution, children.toVector)

  def testNode(name: String, execution: BuiltExecution = BuiltExecution()): BuiltNode.Test = labelledTestNode(name, s"- $name", execution)

  def labelledTestNode(name: String, label: String, execution: BuiltExecution = BuiltExecution()): BuiltNode.Test =
    BuiltNode.Test(name, label, ignored = false, execution)

  def testNodeRunning(name: String, execution: BuiltExecution = BuiltExecution())(suites: BuiltNode.Suite*): BuiltNode.Test =
    testNode(name, execution).copy(suitesRan = suites.toVector)

  /** An execution closed by the event written, in event-log notation without a node prefix, such as `TestFailed(message: "boom")`. */
  def endedByFailure(event: String): BuiltExecution = BuiltExecution.endedBy(event)

  def abortedByRuntimeException(message: String): BuiltExecution =
    endedByFailure(s"""SuiteAborted(throwable: java.lang.RuntimeException ${BuiltNotation.quoted(message)})""")

  /** A message written as an event-log notation event without a node prefix, such as `InfoProvided(message: "hi")`. */
  def providedMessage(event: String): BuiltMessage = BuiltMessage(event)

  def providedInfo(text: String): BuiltMessage = providedMessage(s"""InfoProvided(message: ${BuiltNotation.quoted(text)})""")

  def providedMarkup(text: String): BuiltMessage = providedMessage(s"""MarkupProvided(text: ${BuiltNotation.quoted(text)})""")

  def providedNote(text: String): BuiltMessage = providedMessage(s"""NoteProvided(message: ${BuiltNotation.quoted(text)})""")

  def providedAlert(text: String): BuiltMessage = providedMessage(s"""AlertProvided(message: ${BuiltNotation.quoted(text)})""")

  /** A run-level event written in event-log notation without a node prefix, such as `RunAborted(message: "boom")`. */
  def runEventWritten(event: String): TestEvent =
    TestRunBuilder.build(TestRunPart.Events(s"run: $event")).events.map(_.event) match {
      case Vector(TestEventLogEvent.ScalaTestEvent(_, decoded)) => decoded
      case events                                               => fail(s"$event is not one event: $events")
    }

  def runCompletedAfter(durationMillis: Long): TestEvent = runEventWritten(s"RunCompleted(duration: $durationMillis)")

  def runMessage(event: String): BuiltMessage = providedMessage(event)

  def builtRun(
    topLevelSuites: Seq[BuiltNode.Suite] = Vector.empty,
    ending: Option[RunOutcome] = Some(RunOutcome.Completed),
    starting: Seq[TestEvent] = Vector.empty,
    closing: Seq[TestEvent] = Vector.empty,
    output: Seq[CapturedIO | BuiltMessage] = Vector.empty,
    worker: Option[Worker] = None,
    assigned: Seq[TestClassName] = Vector.empty,
    workerEnded: Option[Boolean] = None,
    failures: Seq[String] = Vector.empty,
    ends: Boolean = true
  ): BuiltRun =
    BuiltRun(
      topLevelSuites.toVector,
      starting.toVector,
      output.toVector,
      closing.toVector,
      ending,
      worker,
      assigned.toVector,
      workerEnded,
      failures.toVector,
      ends
    )

  def runHolding(topLevelSuites: BuiltNode.Suite*): BuiltRun = runEndedAs(RunOutcome.Completed)(topLevelSuites*)

  def runHoldingSuitesNamed(suiteNames: String*): BuiltRun = runHolding(suiteNames.map(suiteNode(_)())*)

  def runEndedAs(outcome: RunOutcome)(topLevelSuites: BuiltNode.Suite*): BuiltRun = builtRun(topLevelSuites, ending = Some(outcome))

  def builtModule(
    runs: Seq[BuiltRun] = Vector(builtRun()),
    name: ModuleName = module,
    attachments: Attachments = Attachments.none,
    startedAt: Option[Long] = None,
    endedAt: Option[Long] = None
  ): BuiltModule =
    BuiltModule(name, runs.toVector, attachments, startedAt, endedAt)

  /**
   * The state of a consolidation started at `startedAt` and given the modules, attachments and selectors. Where
   * `endedAt` is present, the consolidation is ended at that time.
   */
  def consolidationOf(
    modules: Seq[BuiltModule] = Vector(builtModule()),
    attachments: Attachments = Attachments.none,
    moduleSelectors: Seq[ModuleSelector] = Vector.empty,
    startedAt: Long = 0L,
    endedAt: Option[Long] = None
  ): ConsolidatedTestResultState = {
    val clock = clockAt(startedAt)
    val consolidation = ConsolidatedTestResultStateBuilder.start(buildTool, clock)
    moduleSelectors.foreach(consolidation.add)
    attachments.output.foreach(consolidation.add)
    attachments.failures.foreach(consolidation.addFailure)
    modules.foreach(builtModule => written(builtModule, consolidation, clock))
    endedAt.foreach { millis =>
      clock.setTo(millis)
      consolidation.end()
    }
    consolidation.state
  }

  private def written(builtModule: BuiltModule, consolidation: ConsolidatedTestResultStateBuilder, clock: SettableClock): Unit = {
    val moduleBuilder = consolidation.module(builtModule.name)
    builtModule.startedAt.foreach { millis =>
      clock.setTo(millis)
      moduleBuilder.start()
    }
    builtModule.runs.foreach(_.addedTo(moduleBuilder))
    builtModule.attachments.output.foreach(moduleBuilder.add)
    builtModule.attachments.failures.foreach(moduleBuilder.addFailure)
    builtModule.endedAt.foreach { millis =>
      clock.setTo(millis)
      moduleBuilder.end()
    }
  }

  def stateOfRuns(runs: BuiltRun*): ConsolidatedTestResultState = consolidationOf(Vector(builtModule(runs)))

  /** A consolidation started and ended at 0, whose modules not otherwise ended end at 0. */
  def endedStateOf(modules: BuiltModule*): ConsolidatedTestResultState =
    consolidationOf(modules.map(module => if (module.endedAt.isEmpty) module.copy(endedAt = Some(0L)) else module), endedAt = Some(0L))
}
