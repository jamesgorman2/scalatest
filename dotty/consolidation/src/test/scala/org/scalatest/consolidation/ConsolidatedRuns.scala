package org.scalatest.consolidation

import java.time.Instant
import scala.collection.mutable
import org.scalatest.Assertions
import org.scalatest.consolidation.testresults.state.Attachments
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.consolidation.testresults.state.ExecutionNode
import org.scalatest.consolidation.testresults.state.RunResultStateBuilder
import org.scalatest.events.BuiltRunItem
import org.scalatest.events.RunOutcome
import org.scalatest.events.TestRunPart
import org.scalatest.matchers.MatchResult
import org.scalatest.matchers.Matcher

private[consolidation] trait ConsolidatedRuns extends BuiltTrees { this: Assertions =>

  extension (literal: String) {

    def stripExpectedMargin: String =
      literal.stripMargin
        // A CRLF checkout gives the literal CRLF line endings; the output's are LF.
        .replace("\r\n", "\n")

    def interleavingsWith(lines: Vector[TestRunPart]): Vector[Vector[TestRunPart]] =
      ConsolidatedRuns.interleavings(ConsolidatedRuns.eventNotationsOf(literal).map(TestRunPart.Events(_)), lines)
  }

  extension (consolidation: ConsolidatedTestResultStateBuilder) {

    /** Adds a run of `core.test`, feeds it and ends it. */
    def addRunOf(parts: TestRunPart*): Unit = consolidation.addRun(module)(_.addAll(parts*))

    def addRunOf(events: Vector[RunEvent]): Unit = consolidation.addRun(module)(run => events.foreach(run.add))

    /** Adds a run of the module, feeds it, then ends it. */
    def addRun(runModule: ModuleName, worker: Option[Worker] = None)(feed: RunResultStateBuilder => Unit): Unit = {
      val run = consolidation.module(runModule).addRun(worker)
      feed(run)
      run.end()
    }

    /** Ends the consolidation, then writes its state to each writer. */
    def endInto(writers: ConsolidatedWriter*): ConsolidatedTestResultState = {
      consolidation.end()
      val ended = consolidation.state
      ended.writeTo(writers*)
      ended
    }
  }

  extension (state: ConsolidatedTestResultState) {

    def writeTo(writers: ConsolidatedWriter*): Unit = writers.foreach(writer => writer(state))

    def topLevelSuites: Vector[ExecutionNode] = state.modules.flatMap(_.runs).flatMap(_.suites)
  }

  def nodeNamedAmong(topLevelSuites: Vector[ExecutionNode], name: String): ExecutionNode = {
    def withDescendants(node: ExecutionNode): Vector[ExecutionNode] = node +: node.children.flatMap(withDescendants)
    topLevelSuites.flatMap(withDescendants).find(_.name == name).getOrElse(fail(s"the tree holds no suite, scope or test named $name"))
  }

  extension (run: RunResultStateBuilder) {

    def addAll(parts: TestRunPart*): Unit =
      RunWithStartReports.build(parts*).items.foreach {
        case BuiltRunItem.Event(built) => run.add(RunEvent.of(built.event))
        case BuiltRunItem.CapturedLine(stream, line) => run.add(BuiltRun.capturedLineOf(stream, line))
      }
  }

  def outputOfRunFrom(eventLog: String): ColourMarkedOutput = outputOfRunFrom(TestRunPart.Events(eventLog))

  def outputOfRunFrom(parts: TestRunPart*): ColourMarkedOutput = humanReadableOutputOf(stateOfRunFrom(parts*))

  /** The output once `core.test` and the consolidation have ended, so that no number expected is marked with a plus sign. */
  def outputOfEndedModuleAfterRunOf(eventLog: String): ColourMarkedOutput = {
    val consolidation = started()
    consolidation.addRunOf(TestRunPart.Events(eventLog))
    consolidation.module(module).end()
    humanReadableOutputOf(consolidation.endInto())
  }

  /** The state of a consolidation, not ended, holding one ended run of `core.test` fed the parts. */
  def stateOfRunFrom(parts: TestRunPart*): ConsolidatedTestResultState = {
    val consolidation = started()
    consolidation.addRunOf(parts*)
    consolidation.state
  }

  def humanReadableOutputOf(
    state: ConsolidatedTestResultState,
    showsDurations: Boolean = false,
    outputFilters: Set[OutputFilter] = Set.empty
  ): ColourMarkedOutput =
    ColourMarkedOutput(
      new HumanReadableOutput(state, showsDurations, outputFilters).lines.toVector
        .map(line => ConsolidatedRuns.withColoursMarked(line.rendered(true)))
    )

  def humanReadableOutputWith(outputFilters: OutputFilter*)(state: ConsolidatedTestResultState): ColourMarkedOutput =
    humanReadableOutputOf(state, outputFilters = outputFilters.toSet)

  def plainLinesWith(outputFilters: OutputFilter*)(state: ConsolidatedTestResultState): Vector[String] = {
    val lines = humanReadableOutputWith(outputFilters*)(state).plainTreeLines.map(_.trim)
    shouldHoldALine(lines)
    lines
  }

  def plainLinesOf(state: ConsolidatedTestResultState): Vector[String] = plainLinesWith()(state)

  def outputOfModule(
    module: BuiltModule,
    rootAttachments: Attachments = Attachments.none,
    showsDurations: Boolean = false,
    outputFilters: Set[OutputFilter] = Set.empty
  ): ColourMarkedOutput =
    humanReadableOutputOf(consolidationOf(Vector(module), rootAttachments), showsDurations, outputFilters)

  enum Attached {
    case Failure(message: String)
    case Line(line: CapturedIO)

    def row: Vector[String] =
      this match {
        case Failure(message)              => Vector("failure", message.replace("\n", "\\n"))
        case Line(CapturedIO.Stdout(text)) => Vector("stdout line", text.stripLineEnd)
        case Line(CapturedIO.Stderr(text)) => Vector("stderr line", text.stripLineEnd)
      }
  }

  final case class AttachedInOrder(attached: Attached*) {

    def attachments: Attachments =
      Attachments(attached.collect { case Attached.Failure(message) => message }.toVector, attached.collect { case Attached.Line(line) => line }.toVector)

    def table: String = DataTable.of("attachment", "text")(attached.map(_.row)*)
  }

  def linesWrittenFrom(state: ConsolidatedTestResultState)(writerTo: HumanReadableLines => HumanReadableWriter): HumanReadableLines = {
    val output = new HumanReadableLines
    state.writeTo(writerTo(output))
    output
  }

  def outputOfRuns(runs: BuiltRun*): ColourMarkedOutput = humanReadableOutputOf(stateOfRuns(runs*))

  def stateOfRunHolding(topLevelSuites: BuiltNode.Suite*): ConsolidatedTestResultState = stateOfRuns(runHolding(topLevelSuites*))

  def outputOfRunHolding(topLevelSuites: BuiltNode.Suite*): ColourMarkedOutput = humanReadableOutputOf(stateOfRunHolding(topLevelSuites*))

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

  def runEventsFrom(parts: TestRunPart*): Vector[RunEvent] =
    RunWithStartReports.build(parts*).events.map(built => RunEvent.of(built.event))

  final class HumanReadableLines extends Writer {

    private val received = mutable.ArrayBuffer.empty[String]

    def print(flush: Boolean)(text: String): Unit = fail(s"expected the human-readable output written by line, but this was printed: $text")

    def println(line: String): Unit = synchronized(received += line)

    def flush(): Unit = ()

    def lines: Vector[String] = synchronized(received.toVector)

    def linesWithoutSummaryLine: Vector[String] = colourMarkedOutput.treeLines

    def colourMarkedOutput: ColourMarkedOutput = ColourMarkedOutput(lines.map(ConsolidatedRuns.withColoursMarked))

    def coloured: HumanReadableWriter = withFormatting()

    def uncoloured: HumanReadableWriter = withFormatting(OutputFormatting.WithoutColour)

    def withFormatting(outputFormattings: OutputFormatting*): HumanReadableWriter = withFormattingAndFilters(outputFormattings, Vector.empty)

    def withFormattingAndFilters(outputFormattings: Seq[OutputFormatting], outputFilters: Seq[OutputFilter]): HumanReadableWriter =
      HumanReadableWriter(this, outputFormattings.toSet, outputFilters.toSet)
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

    def summaryLineParts: CountsLineParts = CountsLineParts.of(plainSummaryLine)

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

  val popsTest: String = """test "pops", label "- pops""""

  val abortedSpecWithTwoLineScopeOpen: BuiltNode.Suite =
    suiteNode("AbortedSpec", abortedByRuntimeException("database unreachable"))(
      scopeNode("A calculator", BuiltExecution.unclosed)(testNode("adds", BuiltExecution.succeeded)).copy(label = "A calculator\nin base 2")
    )

  def colourMarkerOf(line: String): Option[String] = Option.when(line.startsWith("{"))(line.take(line.indexOf('}') + 1))

  def lineHolding(lines: Vector[String], text: String): String =
    lines.find(_.contains(text)).getOrElse(fail(s"no line of the human-readable output holds `$text`"))

  def runOfCalculatorSuite(events: String*): TestRunPart = runOfCalculatorSuiteEndingWith(completedRunEnding, events*)

  def runOfCalculatorSuiteEndingWith(runEnding: Seq[String], events: String*): TestRunPart =
    TestRunPart.Events(runEndingWith(runEnding, eventLogOfSuite("CalculatorSuite", addsTest, events*)))

  def structureOf(suite: String, nodes: String): String =
    (Vector("structure", s"""  suite "$suite", class "samples.$suite"""") ++ ConsolidatedRuns.nested(nodes, depth = 2)).mkString("\n")

  def structureOfTests(tests: String*): String = tests.map(test => s"""test "$test", label "- $test"""").mkString("\n")

  def suiteRuns(suite: String, tests: Seq[String], occurrenceAmongTestsOfItsName: Int): TestRunPart =
    TestRunPart.Events(
      eventLogOfSuite(
        suite,
        structureOfTests(tests*),
        tests.flatMap(test => Vector(s"""test "$test" #$occurrenceAmongTestsOfItsName: TestStarting""", s"""test "$test" #$occurrenceAmongTestsOfItsName: TestSucceeded"""))*
      )
    )

  // The suites of a run share their tests' names, so each suite's events name its tests by their occurrence in the run.
  def runOfSuites(testsBySuite: (String, Seq[String])*): Vector[TestRunPart] =
    runStarts +: testsBySuite.zipWithIndex.map { case ((suite, tests), index) => suiteRuns(suite, tests, occurrenceAmongTestsOfItsName = index + 1) }.toVector :+ runEndsCompleted

  def startedSelecting(moduleSelectors: Seq[ModuleSelector], clock: () => Instant = clockAt(0L)): ConsolidatedTestResultStateBuilder = {
    val consolidation = started(clock)
    moduleSelectors.foreach(consolidation.add)
    consolidation
  }

  /** The state of a consolidation ended after a run of `core.test` fed the event log's parts. */
  def stateAfterRunOf(eventLogParts: String*): ConsolidatedTestResultState = {
    val consolidation = started()
    consolidation.addRunOf(eventLogParts.map(TestRunPart.Events(_))*)
    consolidation.endInto()
  }

  def consolidateInto(
    writers: Seq[ConsolidatedWriter],
    moduleSelectors: Seq[ModuleSelector] = Vector.empty,
    clock: () => Instant = clockAt(0L)
  )(act: ConsolidatedTestResultStateBuilder => Unit): Unit =
    endAfter(startedSelecting(moduleSelectors, clock), writers)(act)

  def endAfter(consolidation: ConsolidatedTestResultStateBuilder, writers: Seq[ConsolidatedWriter])(act: ConsolidatedTestResultStateBuilder => Unit): Unit = {
    act(consolidation)
    consolidation.endInto(writers*)
  }

  def shouldHoldALine(lines: Seq[String]): Unit =
    // A check that a line is absent passes on an output holding no line.
    if (lines.isEmpty) fail("expected the human-readable output to hold a line, but it holds none")

  def colourMarkedOutputAfter(act: ConsolidatedTestResultStateBuilder => Unit): ColourMarkedOutput = {
    val output = new HumanReadableLines
    consolidateInto(Vector(output.coloured))(act)
    output.colourMarkedOutput
  }

  def colourMarkedOutputFrom(parts: TestRunPart*): ColourMarkedOutput = colourMarkedOutputAfter(_.addRunOf(parts*))

  val sqrtPropSpecRun: BuiltRun = runHolding(suiteNode("SqrtPropSpec")(testNode("sqrt of a square is the root", BuiltExecution.succeeded)))

  lazy val stateOfHaltedCalculatorSuite: ConsolidatedTestResultState = {
    val consolidation = started()
    consolidation.addRunOf(
      TestRunPart.Events(
        runEndingWith(
          Vector("run: RunStopped", "run ended stopped"),
          eventLogOfSuite(
            "CalculatorSuite",
            """
            test "adds", label "- adds"
            scope "A memory", label "A memory"
              test "stores", label "- stores"
              scope "when full", label "when full"
                test "refuses", label "- refuses"
            scope "A history", label "A history"
              test "undoes", label "- undoes", ignored
            suite "RoundingSuite", class "samples.RoundingSuite"
              test "rounds", label "- rounds"
            test "divides", label "- divides"
            """,
            """test "adds": TestStarting""",
            """test "adds": TestFailed(message: "2 did not equal 3")""",
            "run halted on failure"
          )
        )
      )
    )
    consolidation.module(module).end()
    consolidation.endInto()
  }

  lazy val stateOfNotRunSuiteWithFailedPathSpec: ConsolidatedTestResultState = {
    val consolidation = started()
    consolidation.addRunOf(
      TestRunPart.Events(
        runEndingWith(
          Vector("run: RunStopped", "run ended stopped"),
          eventLogOfSuite(
            "LedgerSuites",
            """
            test "posts", label "- posts"
            suite "AuditSuites", class "samples.AuditSuites"
              test "opens", label "- opens"
              suite "AuditPathSpec", class "samples.AuditPathSpec"
                test "audits", label "- audits"
            """,
            """test "posts": TestStarting""",
            """test "posts": TestFailed(message: "2 did not equal 3")""",
            "run halted on failure",
            """suite "AuditPathSpec": SuiteStarting""",
            """test "audits": TestStarting""",
            """test "audits": TestFailed(message: "the ledger does not balance")""",
            """suite "AuditPathSpec": SuiteCompleted"""
          )
        )
      )
    )
    consolidation.module(module).end()
    consolidation.endInto()
  }

  val runEndedAborted: BuiltRun = builtRun(ending = Some(RunOutcome.Aborted))

  val stateOfCalculatorSuiteWhoseAddsFailedAfter12Millis: ConsolidatedTestResultState =
    stateOfRunHolding(suiteNode("CalculatorSuite")(testNode("adds", endedByFailure("TestFailed").closedAfter(12L))))
}

private[consolidation] object ConsolidatedRuns {

  private val markers = Vector(
    "\u001b[0m" -> "{reset}",
    "\u001b[31m" -> "{red}",
    "\u001b[32m" -> "{green}",
    "\u001b[33m" -> "{yellow}",
    "\u001b[38;5;208m" -> "{orange}",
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
