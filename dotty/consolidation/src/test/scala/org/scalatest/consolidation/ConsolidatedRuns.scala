package org.scalatest.consolidation

import java.time.Instant
import scala.collection.mutable
import org.scalatest.Assertions
import org.scalatest.events.BuiltEvent
import org.scalatest.events.BuiltRunItem
import org.scalatest.events.CapturedStream
import org.scalatest.events.RunOutcome
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestRunBuilder
import org.scalatest.events.TestRunPart
import org.scalatest.matchers.MatchResult
import org.scalatest.matchers.Matcher

private[consolidation] trait ConsolidatedRuns extends BuiltTrees { this: Assertions =>

  val otherModule: ModuleName = ModuleName("api.test")

  final class SettableClock(startingAt: Instant) extends (() => Instant) {

    @volatile private var current = startingAt

    def apply(): Instant = current

    def setTo(millis: Long): Unit = current = Instant.ofEpochMilli(millis)
  }

  def clockAt(millis: Long): SettableClock = new SettableClock(Instant.ofEpochMilli(millis))

  extension (literal: String) {

    def stripExpectedMargin: String =
      literal.stripMargin
        // A CRLF checkout gives the literal CRLF line endings; the output's are LF.
        .replace("\r\n", "\n")

    def toRunEvent: RunEvent =
      runEventsOf(TestRunPart.Events(literal)) match {
        case Vector(event) => event
        case events => fail(s"expected one event, but the notation built $events")
      }

    def interleavingsWith(lines: Vector[TestRunPart]): Vector[Vector[TestRunPart]] =
      ConsolidatedRuns.interleavings(ConsolidatedRuns.eventNotationsOf(literal).map(TestRunPart.Events(_)), lines)
  }

  extension (consolidation: Consolidation) {

    def addRunOf(parts: TestRunPart*): EndedRun = consolidation.addRun(module)(feed => feed.addAll(parts*))

    def addRunOf(events: Vector[RunEvent]): EndedRun = consolidation.addRun(module)(feed => events.foreach(event => feed.add(event)))

    def addRunIn(worker: Worker, parts: TestRunPart*): EndedRun = consolidation.addRun(module, Some(worker))(feed => feed.addAll(parts*))

    /** Adds a run in a worker and returns the run's feed, so that a test can call [[RunFeed#workerEnded]] after the event stream has ended. */
    def addRunOfWorker(parts: TestRunPart*): RunFeed = {
      var fed = Option.empty[RunFeed]
      consolidation.addRun(module, Some(workerAt(0, 0))) { feed =>
        feed.addAll(parts*)
        fed = Some(feed)
      }
      fed.getOrElse(fail("the consolidation never gave the run's feed"))
    }

    def addModuleWithNothingAttached(module: ModuleName): Unit = {
      // A module with no run and nothing attached appears under the root only once it has started or ended.
      consolidation.startModule(module)
      consolidation.endModule(module)
    }

    def endInto(writers: ConsolidatedWriter*): ConsolidationState = {
      val ended = consolidation.end()
      ended.write(writers)
      ended.state
    }

    def rootAfterEndingInto(writers: ConsolidatedWriter*): ConsolidatedRoot = {
      consolidation.endInto(writers*)
      consolidation.root
    }
  }

  extension (root: ConsolidatedRoot) {

    def writeTo(writers: ConsolidatedWriter*): Unit = writers.foreach(writer => writer(root))

    def coreTest: ConsolidatedModule = root.modules.find(_.name == module).getOrElse(fail(s"expected the module ${module.value}"))

    def onlyRunOfCoreTest: ConsolidatedRun =
      coreTest.runs match {
        case Vector(run) => run
        case runs => fail(s"expected one run, but the module holds ${runs.size}")
      }

    def topLevelSuites: Vector[AssembledNode] = root.runs.flatMap(_.eventStream.topLevelSuites)

    def nodeNamed(name: String): AssembledNode = nodeNamedAmong(topLevelSuites, name)

    def abortedSuites: Vector[String] = abortedSuitesAmong(topLevelSuites)
  }

  def nodeNamedAmong(topLevelSuites: Vector[AssembledNode], name: String): AssembledNode =
    topLevelSuites.flatMap(_.withDescendants).find(_.name == name).getOrElse(fail(s"the tree holds no suite, scope or test named $name"))

  def abortedSuitesAmong(topLevelSuites: Vector[AssembledNode]): Vector[String] =
    topLevelSuites
      .flatMap(_.withDescendants)
      .filter(node => node.kind == NodeKind.Suite && node.execution.outcome.contains(NodeOutcome.Aborted))
      .map(_.name)

  extension (feed: RunFeed) {

    def addAll(parts: TestRunPart*): Unit =
      TestRunBuilder.build(parts*).items.foreach {
        case BuiltRunItem.Event(built) => feed.add(runEventOf(built))
        case BuiltRunItem.CapturedLine(stream, line) => feed.add(capturedLineOf(stream, line))
      }
  }

  def runAssembledFrom(assembly: RunAssembly, parts: TestRunPart*): AssembledRun = {
    val fed = TestRunBuilder.build(parts*).items.foldLeft(assembly) {
      case (assembly, BuiltRunItem.Event(built)) => assembly.added(built.event)
      case (assembly, BuiltRunItem.CapturedLine(stream, line)) => assembly.added(capturedLineOf(stream, line))
    }
    val ended = fed.withEventStreamEnded
    ended.assembled(ended.assembledWholeEventStream)
  }

  def outputAssembledFrom(eventLog: String): ColourMarkedOutput = outputAssembledFrom(TestRunPart.Events(eventLog))

  def outputAssembledFrom(parts: TestRunPart*): ColourMarkedOutput = humanReadableOutputOf(rootAssembledFrom(parts*))

  def rootAssembledFrom(parts: TestRunPart*): ConsolidatedRoot = rootOfRuns(runAssembledFrom(RunAssembly(module, None), parts*))

  def humanReadableOutputOf(
    root: ConsolidatedRoot,
    showsDurations: Boolean = false,
    filteringCharacters: Set[FilteringCharacter] = Set.empty
  ): ColourMarkedOutput =
    ColourMarkedOutput(
      new HumanReadableOutput(root, showsDurations, filteringCharacters).lines.toVector
        .map(line => ConsolidatedRuns.withColoursMarked(line.rendered(true)))
    )

  def humanReadableOutputUnder(filteringCharacters: FilteringCharacter*)(root: ConsolidatedRoot): ColourMarkedOutput =
    humanReadableOutputOf(root, filteringCharacters = filteringCharacters.toSet)

  /** The tree lines of the output under `filteringCharacters`, without colour markers or indentation. Fails where the output holds no tree line. */
  def plainLinesUnder(filteringCharacters: FilteringCharacter*)(root: ConsolidatedRoot): Vector[String] = {
    val lines = humanReadableOutputUnder(filteringCharacters*)(root).plainTreeLines.map(_.trim)
    shouldHoldALine(lines)
    lines
  }

  def outputOfModule(
    module: ConsolidatedModule,
    rootAttachments: Attachments = Attachments.none,
    rootOutcome: Option[NodeOutcome] = None,
    rootTimes: TimeRange = TimeRange.unmeasured,
    showsDurations: Boolean = false,
    filteringCharacters: Set[FilteringCharacter] = Set.empty
  ): ColourMarkedOutput =
    humanReadableOutputOf(consolidatedRoot(Vector(module), rootOutcome, rootTimes, rootAttachments), showsDurations, filteringCharacters)

  enum Attached {
    case Failure(message: String)
    case Line(line: CapturedLine)

    def row: Vector[String] =
      this match {
        case Failure(message) => Vector("failure", message.replace("\n", "\\n"))
        case Line(CapturedLine.Stdout(text)) => Vector("stdout line", text.stripLineEnd)
        case Line(CapturedLine.Stderr(text)) => Vector("stderr line", text.stripLineEnd)
      }
  }

  final case class AttachedInOrder(attached: Attached*) {

    def attachments: Attachments =
      Attachments(attached.collect { case Attached.Failure(message) => message }.toVector, attached.collect { case Attached.Line(line) => line }.toVector)

    def table: String = DataTable.of("attachment", "text")(attached.map(_.row)*)
  }

  def linesWrittenFrom(root: ConsolidatedRoot)(writerTo: HumanReadableLines => HumanReadableWriter): HumanReadableLines = {
    val output = new HumanReadableLines
    root.writeTo(writerTo(output))
    output
  }

  def outputOfRuns(runs: AssembledRun*): ColourMarkedOutput = humanReadableOutputOf(rootOfRuns(runs*))

  def outputOfRunsCarrying(runs: (Option[NodeOutcome], AssembledRun)*): ColourMarkedOutput = humanReadableOutputOf(rootOfRunsCarrying(runs*))

  def rootOfRunHolding(topLevelSuites: BuiltNode.Suite*): ConsolidatedRoot = rootOfRuns(runHolding(topLevelSuites*))

  def outputOfRunHolding(topLevelSuites: BuiltNode.Suite*): ColourMarkedOutput = humanReadableOutputOf(rootOfRunHolding(topLevelSuites*))

  /** Matches an output whose tree lines, with colour markers removed, show the lines `outline` names:
    *
    *  - in `outline`'s order;
    *  - at `outline`'s relative indentation;
    *  - with no line `outline` leaves out moving one of them under a different parent.
    *
    * `outline` must name at least one line.
    */
  def showLines(outline: String): Matcher[ColourMarkedOutput] = {
    val outlined = ConsolidatedRuns.withLeastIndentationDropped(ConsolidatedRuns.nonBlankLinesOf(outline))
    if (outlined.isEmpty) fail("the outline names no line")
    Matcher { output =>
      val mismatch = output.outlineMismatch(outlined)
      MatchResult(mismatch.isEmpty, mismatch.getOrElse(""), s"the lines named showed as\n${outlined.mkString("\n")}")
    }
  }

  def runEventsOf(parts: TestRunPart*): Vector[RunEvent] = TestRunBuilder.build(parts*).events.map(runEventOf)

  def eventsOf(eventLog: String): Vector[TestEventLogEvent] =
    TestRunBuilder.build(TestRunPart.Events(eventLog)).events.map(_.event)

  def recordedRunOf(eventLog: String): RecordedRun = recordedRunOf(eventsOf(eventLog))

  def recordedRunOf(events: Seq[TestEventLogEvent]): RecordedRun = events.foldLeft(RecordedRun.empty)(_.added(_))

  def topLevelSuitesFrom(eventLog: String): Vector[AssembledNode] = topLevelSuitesFrom(eventsOf(eventLog))

  def topLevelSuitesFrom(events: Seq[TestEventLogEvent]): Vector[AssembledNode] =
    TreeAssembler.topLevelSuitesOf(recordedRunOf(events).withEventStreamEnded)

  private def runEventOf(built: BuiltEvent): RunEvent = RunEvent.of(built.event)

  private def capturedLineOf(stream: CapturedStream, line: String): CapturedLine =
    stream match {
      case CapturedStream.Stdout => CapturedLine.Stdout(line)
      case CapturedStream.Stderr => CapturedLine.Stderr(line)
    }

  final class HumanReadableLines extends (String => Unit) {

    private val received = mutable.ArrayBuffer.empty[String]

    def apply(line: String): Unit = synchronized(received += line)

    def lines: Vector[String] = synchronized(received.toVector)

    def linesWithoutSummaryLine: Vector[String] = colourMarkedOutput.treeLines

    def colourMarkedOutput: ColourMarkedOutput = ColourMarkedOutput(lines.map(ConsolidatedRuns.withColoursMarked))

    def coloured: HumanReadableWriter = withFormatting()

    def uncoloured: HumanReadableWriter = withFormatting(FormattingCharacter.WithoutColour)

    def withFormatting(characters: FormattingCharacter*): HumanReadableWriter = withCharacters(characters, Vector.empty)

    def withCharacters(formattingCharacters: Seq[FormattingCharacter], filteringCharacters: Seq[FilteringCharacter]): HumanReadableWriter =
      HumanReadableWriter(this, formattingCharacters.toSet, filteringCharacters.toSet)
  }

  final case class ColourMarkedOutput(lines: Vector[String]) {

    def treeLines: Vector[String] = lines.dropRight(1)

    def tree: String = treeLines.mkString("\n")

    def unindentedTreeLines: Vector[String] = treeLines.map(ConsolidatedRuns.unindented)

    lazy val plainTreeLines: Vector[String] = treeLines.map(ConsolidatedRuns.plain)

    def plainTree: String = plainTreeLines.mkString("\n")

    /** The first tree line whose text, without colour markers or indentation, is `line`, then every line below it. */
    def plainSubtreeAt(line: String): String = {
      val at = plainTreeLines.indexWhere(ConsolidatedRuns.unindented(_) == line)
      if (at < 0) fail(s"no line of the human-readable output is `$line`")
      val headIndentation = ConsolidatedRuns.indentationOf(plainTreeLines(at))
      val below = plainTreeLines.drop(at + 1).takeWhile(ConsolidatedRuns.indentationOf(_) > headIndentation)
      ConsolidatedRuns.withLeastIndentationDropped(plainTreeLines(at) +: below).mkString("\n")
    }

    def summaryLine: String = lines.lastOption.getOrElse(fail("the human-readable output has no line"))

    def plainSummaryLine: String = ConsolidatedRuns.plain(summaryLine)

    /** The summary line's counts, such as `Tests: 1 of 2 run` and `ignored 1`, without colour markers. */
    def plainSummaryLineParts: Vector[String] = plainSummaryLine.split("""\. |, |(?<= run): """).toVector

    def outlineMismatch(outline: Vector[String]): Option[String] = {
      val named = outline.map(ConsolidatedRuns.unindented).toSet
      val namedAt = plainTreeLines.indices.filter(index => named.contains(ConsolidatedRuns.unindented(plainTreeLines(index)))).toVector
      val shown = ConsolidatedRuns.withLeastIndentationDropped(namedAt.map(plainTreeLines))
      if (shown != outline) {
        Some(s"the lines named showed as\n${shown.mkString("\n")}\nnot as\n${outline.mkString("\n")}")
      } else {
        namedAt.zip(namedAt.drop(1)).flatMap((previousAt, nextAt) => underAnotherParentMismatch(previousAt, nextAt)).headOption
      }
    }

    private def underAnotherParentMismatch(previousAt: Int, nextAt: Int): Option[String] = {
      val previous = plainTreeLines(previousAt)
      val next = plainTreeLines(nextAt)
      val nextIsUnderPrevious = ConsolidatedRuns.indentationOf(next) > ConsolidatedRuns.indentationOf(previous)
      def isOutsidePrevious(line: String): Boolean = ConsolidatedRuns.indentationOf(line) <= ConsolidatedRuns.indentationOf(previous)
      def isOutsideParentOfNext(line: String): Boolean = ConsolidatedRuns.indentationOf(line) < ConsolidatedRuns.indentationOf(next)
      def putsNextUnderAnotherParent(line: String): Boolean =
        if (nextIsUnderPrevious) isOutsidePrevious(line) else isOutsideParentOfNext(line)
      plainTreeLines
        .slice(previousAt + 1, nextAt)
        .find(putsNextUnderAnotherParent)
        .map(line => s"`${line.trim}` sits between `${previous.trim}` and `${next.trim}`, putting `${next.trim}` under another parent")
    }
  }

  val runStarts: TestRunPart = TestRunPart.Events("run started\nrun: RunStarting")

  val runEndsCompleted: TestRunPart = TestRunPart.Events("run: RunCompleted\nrun ended completed")

  val completedRunEnding: Vector[String] = Vector("run ended completed")

  def completedRunOf(events: String*): String = runEndingWith(completedRunEnding, events*)

  def runEndingWith(runEnding: Seq[String], events: String*): String = (("run started" +: events) ++ runEnding).mkString("\n")

  def eventLogOfSuite(suite: String, nodes: String, events: String*): String =
    eventLogOfStartedSuite(suite, nodes, (events :+ s"""suite "$suite": SuiteCompleted""")*)

  def eventLogOfStartedSuite(suite: String, nodes: String, events: String*): String =
    (structureOf(suite, nodes) +: s"""suite "$suite": SuiteStarting""" +: events.flatMap(ConsolidatedRuns.eventLinesOf)).mkString("\n")

  val addsTest: String = """test "adds", label "- adds""""

  val addsSucceeds: Vector[String] = Vector("""test "adds": TestStarting""", """test "adds": TestSucceeded""")

  def runOfCalculatorSuite(events: String*): TestRunPart = runOfCalculatorSuiteEndingWith(completedRunEnding, events*)

  def runOfCalculatorSuiteEndingWith(runEnding: Seq[String], events: String*): TestRunPart =
    TestRunPart.Events(runEndingWith(runEnding, eventLogOfSuite("CalculatorSuite", addsTest, events*)))

  def runOfCalculatorSuiteHolding(nodes: String, events: String*): TestRunPart =
    TestRunPart.Events(completedRunOf(eventLogOfSuite("CalculatorSuite", nodes, events*)))

  val runWithSucceededTest: TestRunPart = runOfCalculatorSuite(addsSucceeds*)

  def structureOf(suite: String, nodes: String): String =
    (Vector("structure", s"""  suite "$suite", class "samples.$suite"""") ++ ConsolidatedRuns.nested(nodes, depth = 2)).mkString("\n")

  def suiteRuns(suite: String, tests: Seq[String], occurrenceAmongTestsOfItsName: Int): TestRunPart =
    TestRunPart.Events(
      eventLogOfSuite(
        suite,
        tests.map(test => s"""test "$test", label "- $test"""").mkString("\n"),
        tests.flatMap(test => Vector(s"""test "$test" #$occurrenceAmongTestsOfItsName: TestStarting""", s"""test "$test" #$occurrenceAmongTestsOfItsName: TestSucceeded"""))*
      )
    )

  // The suites of a run share their tests' names, so each suite's events name its tests by their occurrence in the run.
  def runOfSuites(testsBySuite: (String, Seq[String])*): Vector[TestRunPart] =
    runStarts +: testsBySuite.zipWithIndex.map { case ((suite, tests), index) => suiteRuns(suite, tests, occurrenceAmongTestsOfItsName = index + 1) }.toVector :+ runEndsCompleted

  def workerAt(forkGroup: Int, workerIndex: Int): Worker =
    Worker(ForkGroup.at(forkGroup), WorkerIndex(workerIndex))

  def started(clock: () => Instant = clockAt(0L), moduleSelectors: Seq[ModuleSelector] = Vector.empty): Consolidation =
    Consolidation.start(moduleSelectors, buildTool, clock)

  def consolidateInto(
    writers: Seq[ConsolidatedWriter],
    moduleSelectors: Seq[ModuleSelector] = Vector.empty,
    clock: () => Instant = clockAt(0L)
  )(act: Consolidation => Unit): Unit =
    endAfter(started(clock, moduleSelectors), writers)(act)

  def endAfter(consolidation: Consolidation, writers: Seq[ConsolidatedWriter])(act: Consolidation => Unit): Unit = {
    act(consolidation)
    consolidation.endInto(writers*)
  }

  def shouldHoldALine(lines: Seq[String]): Unit =
    // A check that a line is absent passes on an output holding no line.
    if (lines.isEmpty) fail("expected the human-readable output to hold a line, but it holds none")

  def colourMarkedOutputAfter(act: Consolidation => Unit): ColourMarkedOutput = {
    val output = new HumanReadableLines
    consolidateInto(Vector(output.coloured))(act)
    output.colourMarkedOutput
  }

  def colourMarkedOutputFrom(parts: TestRunPart*): ColourMarkedOutput = colourMarkedOutputAfter(_.addRunOf(parts*))

  val sqrtPropSpecEventLog: String =
    """
    run started
    structure
      suite "SqrtPropSpec", class "samples.SqrtPropSpec"
        test "sqrt of a square is the root", label "- sqrt of a square is the root"
    suite "SqrtPropSpec": SuiteStarting
    test "sqrt of a square is the root": TestStarting
    test "sqrt of a square is the root": TestSucceeded
    suite "SqrtPropSpec": SuiteCompleted
    run ended completed
    """

  def addSqrtPropSpecRun(consolidation: Consolidation): Unit =
    consolidation.addRunOf(TestRunPart.Events(sqrtPropSpecEventLog))

  val sqrtPropSpecRun: AssembledRun =
    assembledRun(assembledEventStream(Vector(suiteNode("SqrtPropSpec")(testNode("sqrt of a square is the root", BuiltExecution.succeeded)))))

  val runEndedAborted: AssembledRun = assembledRun(assembledEventStream(recordedOutcome = Some(RunOutcome.Aborted)))

  val rootOfCalculatorSuiteWhoseAddsFailedAfter12Millis: ConsolidatedRoot =
    rootOfRunHolding(suiteNode("CalculatorSuite")(testNode("adds", endedByFailure("TestFailed").closedAfter(12L))))
}

private[consolidation] object ConsolidatedRuns {

  private val markers = Vector(
    "\u001b[0m" -> "{reset}",
    "\u001b[31m" -> "{red}",
    "\u001b[32m" -> "{green}",
    "\u001b[33m" -> "{yellow}",
    "\u001b[36m" -> "{cyan}"
  )

  def withColoursMarked(line: String): String =
    markers.foldLeft(line) { case (marked, (sequence, marker)) => marked.replace(sequence, marker) }

  private def plain(line: String): String = markers.foldLeft(line) { case (stripped, (_, marker)) => stripped.replace(marker, "") }

  private def unindented(line: String): String = line.dropWhile(_ == ' ')

  private def indentationOf(line: String): Int = line.takeWhile(_ == ' ').length

  private def nonBlankLinesOf(notation: String): Vector[String] = notation.linesIterator.filter(_.trim.nonEmpty).toVector

  private def eventLinesOf(notation: String): Vector[String] = nonBlankLinesOf(notation).map(_.trim)

  def withLeastIndentationDropped(lines: Vector[String]): Vector[String] = {
    val leastIndentation = lines.map(indentationOf).minOption.getOrElse(0)
    lines.map(_.drop(leastIndentation))
  }

  private def nested(notation: String, depth: Int): Vector[String] = withLeastIndentationDropped(nonBlankLinesOf(notation)).map("  " * depth + _)

  private def eventNotationsOf(eventLog: String): Vector[String] = {
    val lines = nonBlankLinesOf(eventLog)
    val leastIndentation = lines.map(indentationOf).min
    lines.foldLeft(Vector.empty[String]) { (events, line) =>
      if (indentationOf(line) == leastIndentation || events.isEmpty) {
        events :+ line
      } else {
        events.init :+ (events.last + "\n" + line)
      }
    }
  }

  private def interleavings(first: Vector[TestRunPart], second: Vector[TestRunPart]): Vector[Vector[TestRunPart]] =
    if (first.isEmpty) {
      Vector(second)
    } else if (second.isEmpty) {
      Vector(first)
    } else {
      interleavings(first.tail, second).map(first.head +: _) ++ interleavings(first, second.tail).map(second.head +: _)
    }
}
