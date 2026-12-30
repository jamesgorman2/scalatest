package org.scalatest.consolidation

import java.time.Duration
import org.scalatest.Resources
import org.scalatest.consolidation.ExecutionNodeTree.descendants
import org.scalatest.consolidation.ExecutionNodeTree.kind
import org.scalatest.consolidation.testresults.state.Attachments
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.ExecutionMessage
import org.scalatest.consolidation.testresults.state.ExecutionNode
import org.scalatest.consolidation.testresults.state.Message
import org.scalatest.consolidation.testresults.state.MessageKind
import org.scalatest.consolidation.testresults.state.ModuleResultState
import org.scalatest.consolidation.testresults.state.NodeKind
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.consolidation.testresults.state.NodeResultState.NotRunReason
import org.scalatest.consolidation.testresults.state.RunOutput
import org.scalatest.consolidation.testresults.state.RunResultState
import org.scalatest.consolidation.testresults.state.ScopeState
import org.scalatest.consolidation.testresults.state.SuiteState
import org.scalatest.consolidation.testresults.state.TestClassNotRun
import org.scalatest.consolidation.testresults.state.TestState
import org.scalatest.events.IndentedText
import org.scalatest.tools.AnsiColor
import org.scalatest.tools.AnsiCyan
import org.scalatest.tools.AnsiGreen
import org.scalatest.tools.AnsiOrange
import org.scalatest.tools.AnsiRed
import org.scalatest.tools.AnsiYellow
import org.scalatest.tools.StringReporter
import org.scalatest.tools.ThrowableView

private[consolidation] final case class Segment(text: String, colour: Option[AnsiColor]) {

  def rendered(coloured: Boolean): String =
    if (coloured)
      colour.map(_.code + text + StringReporter.ansiReset).getOrElse(text)
    else
      text

  def splitAtLineBreaks: Vector[Segment] = text.split("\n", -1).toVector.map(piece => Segment(piece.stripSuffix("\r"), colour))
}

private[consolidation] object Segment {

  def apply(text: String, colour: AnsiColor): Segment = Segment(text, Some(colour))
}

private[consolidation] final case class OutputLine(depth: Int, segments: Vector[Segment]) {

  def rendered(coloured: Boolean): String = ("  " * depth) + segments.map(_.rendered(coloured)).mkString

  def inRed: OutputLine = copy(segments = Vector(Segment(segments.map(_.text).mkString, AnsiRed)))
}

private[consolidation] final class HumanReadableOutput(consolidation: ConsolidatedTestResultState, showsDurations: Boolean, outputFilters: Set[OutputFilter]) {

  private val runStoppedLine = "*** RUN STOPPED ***"

  private val rootLine = "Consolidated tests:"

  private val rootAbortedLine = "*** CONSOLIDATED TESTS ABORTED ***"

  private val moduleAbortedLine = "*** MODULE ABORTED ***"

  private val notRunNote = "*** NOT RUN ***"

  private val nodeTreeFilter = new NodeTreeFilter(outputFilters)

  def lines: Seq[OutputLine] = {
    val modules = consolidation.modules.filter(isShown)
    treeLines(modules) :+ OutputLine(0, SummaryLine.of(modules))
  }

  private def isShown(module: ModuleResultState): Boolean = !module.outcome.contains(NodeResultState.NoTestsMatched)

  private def treeLines(modules: Vector[ModuleResultState]): Vector[OutputLine] = {
    val attachments = consolidation.attachments
    if (attachments.isEmpty) modules.flatMap(moduleLines(_, 0))
    else
      headingLines(rootLine, consolidation.duration.duration, consolidation.failed, 0) ++ modules.flatMap(moduleLines(_, 1)) ++
        outcomeAndAttachmentLines(rootAbortedLine, consolidation.outcome, attachments, 1)
  }

  private def moduleLines(module: ModuleResultState, depth: Int): Vector[OutputLine] = {
    val (shownRuns, hiddenRuns) = module.runs.partition(showsItsLine)
    // A stable sort keeps suites that share a name in order of their runs' numbers, then in the order each run lists them.
    val hiddenRunsSuites = hiddenRuns.flatMap(_.suites).sortBy(_.name)
    moduleHeadingLines(module, depth) ++ hiddenRunsSuites.flatMap(topLevelSuiteLines(_, depth + 1)) ++
      shownRuns.flatMap(runLines(_, depth + 1)) ++ module.testClassesNotRun.flatMap(testClassNotRunLines(_, depth + 1)) ++
      outcomeAndAttachmentLines(moduleAbortedLine, module.outcome, module.attachments, depth + 1)
  }

  private def moduleHeadingLines(module: ModuleResultState, depth: Int): Vector[OutputLine] = {
    val name = "[" + module.name.displayName + "]"
    val (text, colour) = module.outcome match {
      case Some(NodeResultState.NotRun(reason)) => (notRunText(name, reason), notRunColour(reason))
      case _ => (name, AnsiCyan)
    }
    headingLines(text, module.duration.duration, module.failed, depth, colour)
  }

  private def testClassNotRunLines(notRun: TestClassNotRun, depth: Int): Vector[OutputLine] =
    linesOf(notRunText(notRun.className.value, notRun.reason), depth, notRunColour(notRun.reason))

  private def notRunText(text: String, reason: NotRunReason): String = {
    val reasonText = reason match {
      case NotRunReason.HaltOnFailure => "halt on failure"
      case NotRunReason.CouldNotStart => "could not start"
      case NotRunReason.RunStopped => "run stopped"
    }
    Resources.specTextAndNote(text, s"$notRunNote ($reasonText)")
  }

  private def abortedText(text: String, cause: AbortCause): String = {
    val note = cause match {
      case AbortCause.Incomplete => s"${Resources.abortedNote} (incomplete)"
      case AbortCause.NotRun => notRunNote
      case _ => Resources.abortedNote
    }
    Resources.specTextAndNote(text, note)
  }

  private def notRunColour(reason: NotRunReason): AnsiColor =
    reason match {
      case NotRunReason.HaltOnFailure => AnsiYellow
      case NotRunReason.CouldNotStart | NotRunReason.RunStopped => AnsiOrange
    }

  private def headingLines(text: String, duration: Option[Duration], failed: Boolean, depth: Int, colour: AnsiColor = AnsiCyan): Vector[OutputLine] =
    inRedWhereFailed(failed, linesOf(withDuration(text, duration), depth, colour))

  private def showsItsLine(run: RunResultState): Boolean =
    run.output.nonEmpty || run.outcome.nonEmpty || run.ranNoneOfItsAssignedTestClasses

  private def outcomeAndAttachmentLines(abortedLine: String, outcome: Option[NodeResultState], attachments: Attachments, depth: Int): Vector[OutputLine] = {
    val abortLines = if (outcome.exists(_.isInstanceOf[NodeResultState.Aborted])) linesOf(abortedLine, depth, AnsiRed) else Vector.empty
    attachments.output.flatMap(linesOf(_, depth)) ++ abortLines ++ attachedFailureLines(attachments.failures, depth + 1)
  }

  private def attachedFailureLines(failures: Vector[String], depth: Int): Vector[OutputLine] = failures.flatMap(linesOf(_, depth, AnsiRed))

  private def runLines(run: RunResultState, depth: Int): Vector[OutputLine] = {
    headingLines(s"Run ${run.number.value}:", run.reportedDuration, run.failed, depth) ++ run.suites.flatMap(topLevelSuiteLines(_, depth + 1)) ++
      nodeTreeFilter.filtered(run.output).flatMap(outputLines(_, depth + 1)) ++ runEndLines(run, depth + 1) ++
      attachedFailureLines(run.failures, depth + 2)
  }

  private def outputLines(output: RunOutput, depth: Int): Vector[OutputLine] =
    output match {
      case RunOutput.Provided(message) => messageLines(message, depth)
      case RunOutput.Captured(line) => linesOf(line, depth)
    }

  private def linesOf(line: CapturedIO, depth: Int): Vector[OutputLine] =
    line match {
      case CapturedIO.Stdout(text) => linesOf(Vector(Segment("[stdout] " + text, None)), depth)
      case CapturedIO.Stderr(text) => linesOf("[stderr] " + text, depth, AnsiYellow)
    }

  private def runEndLines(run: RunResultState, depth: Int): Vector[OutputLine] =
    run.outcome match {
      case Some(NodeResultState.Aborted(AbortCause.Reported(Some(message), throwable))) =>
        linesOf(Resources.runAborted, depth, AnsiRed) ++ runAbortLines(message, throwable, depth + 1)
      case Some(_: NodeResultState.Aborted) =>
        linesOf(Resources.runAborted, depth, AnsiRed)
      case Some(NodeResultState.Stopped) =>
        linesOf(runStoppedLine, depth, AnsiRed)
      case _ =>
        Vector.empty
    }

  private def runAbortLines(message: String, throwable: Option[ThrowableView], depth: Int): Vector[OutputLine] = {
    val linesAfterFirst = errorLines(Resources.abortedNote, _ => Resources.runAborted, message, throwable, Vector.empty, None, None, None).tail
    // ScalaTest 3.2.20 prints a run abort's message on the line after `*** RUN ABORTED ***`, then the lines it prints
    // under any error event's first line.
    linesUnder(Vector(message).filter(_.nonEmpty) ++ linesAfterFirst, throwable, depth, AnsiRed)
  }

  private def withDuration(text: String, duration: Option[Duration]): String =
    if (showsDurations)
      duration.map(durationText).map(Resources.withDuration(text, _)).getOrElse(text)
    else
      text

  private def durationText(duration: Duration): String = StringReporter.makeDurationString(duration.toMillis)

  private def withDuration(segments: Vector[Segment], duration: Option[Duration]): Vector[Segment] =
    segments.init :+ segments.last.copy(text = withDuration(segments.last.text, duration))

  private def topLevelSuiteLines(suite: SuiteState, depth: Int): Vector[OutputLine] = nodeLines(nodeTreeFilter.filtered(suite), depth)

  private def nodeLines(filtered: FilteredNode, depth: Int): Vector[OutputLine] =
    filtered match {
      case FilteredNode.Omitted =>
        Vector.empty
      case kept: FilteredNode.Kept =>
        val node = kept.node
        inRedWhereFailed(node.failed, ownLines(node, depth)) ++ contentLines(kept, depth + 1) ++ endingLines(node, depth + 1) ++
          notRunCountLines(node, depth + 1)
    }

  private def inRedWhereFailed(failed: Boolean, lines: Vector[OutputLine]): Vector[OutputLine] =
    if (failed) lines.map(_.inRed) else lines

  private def ownLines(node: ExecutionNode, depth: Int): Vector[OutputLine] = {
    val duration = node.reportedDuration
    node match {
      case suite: SuiteState =>
        linesOf(withDuration(suiteNameLine(suite.name), duration), depth, suiteNameColour(suite))
      case scope: ScopeState =>
        linesOf(withDuration(Vector(scopeLine(scope)), duration), depth)
      case test: TestState =>
        testLines(test, duration, depth)
    }
  }

  private def suiteNameColour(suite: SuiteState): AnsiColor =
    suite.outcome match {
      case Some(NodeResultState.NotRun(reason)) => notRunColour(reason)
      case _ => AnsiGreen
    }

  private def contentLines(kept: FilteredNode.Kept, depth: Int): Vector[OutputLine] = {
    val messages = kept.shownMessages
    def renderedLines(placedMessages: Vector[ExecutionMessage]): Vector[OutputLine] =
      placedMessages.flatMap(placed => messageLines(placed.message, depth))
    def messageLinesAfter(childrenBefore: Int): Vector[OutputLine] = renderedLines(messages.filter(_.childrenBefore == childrenBefore))
    if (kept.node.isCollapsed)
      renderedLines(messages)
    else {
      val childLines = kept.children.map(nodeLines(_, depth))
      childLines.zipWithIndex.flatMap((lines, childrenBefore) => messageLinesAfter(childrenBefore) ++ lines) ++ messageLinesAfter(childLines.size)
    }
  }

  private def endingLines(node: ExecutionNode, depth: Int): Vector[OutputLine] =
    node match {
      case suite: SuiteState => suiteEndingLines(suite, depth)
      case _ => Vector.empty
    }

  private def notRunCountLines(node: ExecutionNode, depth: Int): Vector[OutputLine] = {
    val notRun = if (node.isCollapsed) node.descendants.filter(colourIfNotRun(_).nonEmpty) else Vector.empty
    // No suite below a collapsed node started, so none of them reported that it aborted. All the nodes counted therefore
    // have the same reason, and so the same colour.
    notRun.headOption.flatMap(colourIfNotRun) match {
      case Some(colour) => linesOf(countLine(notRun), depth, colour)
      case None => Vector.empty
    }
  }

  private def colourIfNotRun(node: ExecutionNode): Option[AnsiColor] =
    node.outcome.collect {
      case NodeResultState.NotRun(reason) => notRunColour(reason)
      case NodeResultState.Aborted(AbortCause.NotRun) => AnsiRed
    }

  private def countLine(notRun: Vector[ExecutionNode]): String = {
    def counted(kind: String, count: Int): Option[String] = if (count == 0) None else Some(s"$count $kind" + (if (count == 1) "" else "s"))
    val counts = NodeKind.values.toVector.flatMap(kind => counted(kind.word, notRun.count(_.kind == kind)))
    "(" + counts.mkString(", ") + " not run)"
  }

  private def suiteNameLine(name: String): String =
    StringReporter.stringToPrintWhenNoError(Resources.suiteStarting, formatterOf(name + ":"), name, None, None, presentAllDurations = false, presentUnformatted = false).mkString

  private def suiteEndingLines(suite: SuiteState, depth: Int): Vector[OutputLine] =
    suite.outcome match {
      case Some(NodeResultState.NotRun(reason)) =>
        linesOf(notRunText(suite.className.value, reason), depth, notRunColour(reason))
      case Some(NodeResultState.Aborted(AbortCause.Reported(Some(message), throwable))) =>
        failureLines(FailureEnding.SuiteAborted, message, throwable, formatterOf(suite.className.value), Some(suite.name), None, None, depth)
      case Some(NodeResultState.Aborted(cause)) =>
        linesOf(abortedText(suite.className.value, cause), depth, AnsiRed)
      case _ =>
        Vector.empty
    }

  private def scopeLine(scope: ScopeState): Segment =
    scope.outcome match {
      case Some(NodeResultState.Pending) =>
        Segment(Resources.specTextAndNote(scope.label, Resources.pendingNote), AnsiYellow)
      case Some(NodeResultState.Aborted(cause)) =>
        Segment(abortedText(scopeText(scope), cause), AnsiRed)
      case Some(NodeResultState.NotRun(reason)) =>
        Segment(notRunText(scopeText(scope), reason), notRunColour(reason))
      case _ =>
        Segment(scopeText(scope), AnsiGreen)
    }

  private def scopeText(scope: ScopeState): String =
    StringReporter.stringToPrintWhenNoError(Resources.scopeOpened, formatterOf(scope.label), "", None, Some(scope.name), presentAllDurations = false, presentUnformatted = false).mkString

  private def testLines(test: TestState, duration: Option[Duration], depth: Int): Vector[OutputLine] =
    test.outcome match {
      case Some(NodeResultState.Failed(message, throwable, analysis)) =>
        failureLines(FailureEnding.TestFailed(analysis), message, throwable, formatterOf(test.label), None, Some(test.name), duration, depth)
      case Some(NodeResultState.Canceled(message, throwable)) =>
        failureLines(FailureEnding.TestCanceled, message, throwable, formatterOf(test.label), None, Some(test.name), duration, depth)
      case Some(NodeResultState.Aborted(AbortCause.Reported(Some(message), throwable))) =>
        failureLines(FailureEnding.SuiteAborted, message, throwable, formatterOf(test.label), None, Some(test.name), duration, depth)
      case _ =>
        linesOf(withDuration(Vector(testLine(test)), duration), depth)
    }

  private def testLine(test: TestState): Segment =
    test.outcome match {
      case Some(NodeResultState.Ignored) =>
        Segment(Resources.specTextAndNote(test.label, Resources.ignoredNote), AnsiYellow)
      case Some(NodeResultState.Pending) =>
        Segment(Resources.specTextAndNote(test.label, Resources.pendingNote), AnsiYellow)
      case Some(NodeResultState.Aborted(cause)) =>
        Segment(abortedText(test.label, cause), AnsiRed)
      case Some(NodeResultState.NotRun(reason)) =>
        Segment(notRunText(test.label, reason), notRunColour(reason))
      case _ =>
        Segment(StringReporter.stringToPrintWhenNoError(Resources.testSucceeded, formatterOf(test.label), "", Some(test.name), None, presentAllDurations = false, presentUnformatted = false).mkString, AnsiGreen)
    }

  private def messageLines(message: Message, depth: Int): Vector[OutputLine] =
    message.kind match {
      case MessageKind.Info =>
        markedMessageLines(message, Resources.infoProvidedNote, Resources.infoProvided, depth, AnsiGreen)
      case MessageKind.Note =>
        markedMessageLines(message, Resources.noteProvidedNote, Resources.noteProvided, depth, AnsiGreen)
      case MessageKind.Alert =>
        markedMessageLines(message, Resources.alertProvidedNote, Resources.alertProvided, depth, AnsiYellow)
      case MessageKind.Markup =>
        StringReporter.stringToPrintWhenMarkup(formatterOf(markOf(message) + message.text), None, None, message.text, presentUnformatted = false).flatMap(linesOf(_, depth, AnsiGreen))
    }

  private def markedMessageLines(
    message: Message,
    note: String,
    errorMessage: Any => String,
    depth: Int,
    colour: AnsiColor
  ): Vector[OutputLine] = {
    val markedText = markOf(message) + message.text
    val linesAfterFirst = errorLines(note, errorMessage, message.text, message.throwable, Vector.empty, formatterOf(markedText), None, None).tail
    linesOf(markedText, depth, colour) ++ linesUnder(linesAfterFirst, message.throwable, depth + 1, colour)
  }

  private def markOf(message: Message): String =
    // The kind's word replaces ScalaTest 3.2.20's icon.
    "[" + message.kind.word + "] "

  private def errorLines(
    note: String,
    errorMessage: Any => String,
    message: String,
    throwable: Option[ThrowableView],
    analysis: IndexedSeq[String],
    formatter: Option[IndentedText],
    suiteName: Option[String],
    testName: Option[String]
  ): Vector[String] = {
    def linesWith(shown: Option[ThrowableView]): Vector[String] =
      StringReporter.stringsToPrintOnError(
        note,
        errorMessage,
        message,
        shown,
        analysis.toVector,
        formatter,
        suiteName,
        testName,
        None,
        presentUnformatted = false,
        presentAllDurations = false,
        presentShortStackTraces = false,
        presentFullStackTraces = false,
        presentFilePathname = false
      )
    throwable match {
      case Some(view) if stringReporterThrowsOn(message, view) =>
        // Core's `StringReporter` keeps ScalaTest 3.2.20's NullPointerException for this case, so this builds the lines
        // `StringReporter` prints for a throwable whose message is `""`.
        val withoutThrowable = linesWith(None)
        withoutThrowable.head +: (lineNumberLines(view) ++ withoutThrowable.tail ++ stackTraceLinesOf(throwable))
      case _ =>
        linesWith(throwable)
    }
  }

  private def failureLines(
    ending: FailureEnding,
    message: String,
    throwable: Option[ThrowableView],
    formatter: Option[IndentedText],
    suiteName: Option[String],
    testName: Option[String],
    duration: Option[Duration],
    depth: Int
  ): Vector[OutputLine] = {
    val (note, errorMessage, analysis) = ending match {
      case FailureEnding.TestFailed(failureAnalysis) => (Resources.failedNote, Resources.testFailed _, failureAnalysis)
      case FailureEnding.TestCanceled => (Resources.canceledNote, Resources.testCanceled _, Vector.empty)
      case FailureEnding.SuiteAborted => (Resources.abortedNote, Resources.suiteAborted _, Vector.empty)
    }
    val lines = errorLines(note, errorMessage, message, throwable, analysis, formatter, suiteName, testName)
    firstLineAndLinesUnder(withDuration(lines.head, duration) +: lines.tail, throwable, depth, AnsiRed)
  }

  private def stringReporterThrowsOn(message: String, throwable: ThrowableView): Boolean =
    message.trim.isEmpty && throwable.message.isEmpty

  private def lineNumberLines(throwable: ThrowableView): Vector[String] =
    if (throwable.isPropertyCheckFailure || throwable.stackDepth.isEmpty) Vector.empty
    else Vector(StringReporter.withPossibleLineNumber("", Some(throwable), presentFilePathname = false)).filter(_.nonEmpty)

  private def stackTraceLinesOf(throwable: Option[ThrowableView]): Vector[String] =
    StringReporter.stackTraceLines(throwable, presentShortStackTraces = false, presentFullStackTraces = false).toVector

  private def linesUnder(lines: Vector[String], throwable: Option[ThrowableView], depth: Int, colour: AnsiColor): Vector[OutputLine] = {
    val stackTraceLineCount = stackTraceLinesOf(throwable).size
    val (messageLines, stackTraceLines) = lines.splitAt(lines.size - stackTraceLineCount)
    messageLines.flatMap(linesOf(_, depth, colour)) ++
      // A line is classed as a frame line before it is split, so a throwable message's continuation starting `at `
      // stays at the depth of the message's first line.
      stackTraceLines.flatMap(line => linesOf(line, if (isFrameLine(line)) depth + 1 else depth, colour))
  }

  private def firstLineAndLinesUnder(lines: Vector[String], throwable: Option[ThrowableView], depth: Int, colour: AnsiColor): Vector[OutputLine] =
    linesOf(lines.head, depth, colour) ++ linesUnder(lines.tail, throwable, depth + 1, colour)

  private def linesOf(text: String, depth: Int, colour: AnsiColor): Vector[OutputLine] =
    linesOf(Vector(Segment(text, colour)), depth)

  private def linesOf(segments: Vector[Segment], depth: Int): Vector[OutputLine] = {
    val segmentsByLine = segments.foldLeft(Vector(Vector.empty[Segment]))(withSegmentAdded)
    val withoutTrailingEmptyLines = segmentsByLine.reverse.dropWhile(isEmptyLine).reverse
    val lines = if (withoutTrailingEmptyLines.isEmpty) segmentsByLine.take(1) else withoutTrailingEmptyLines
    lines.map(OutputLine(depth, _))
  }

  private def isEmptyLine(line: Vector[Segment]): Boolean = line.forall(_.text.isEmpty)

  private def withSegmentAdded(segmentsByLine: Vector[Vector[Segment]], segment: Segment): Vector[Vector[Segment]] = {
    val pieces = segment.splitAtLineBreaks
    (segmentsByLine.init :+ (segmentsByLine.last :+ pieces.head)) ++ pieces.tail.map(Vector(_))
  }

  private def isFrameLine(line: String): Boolean =
    // A class name holds no space, so neither a throwable's first line nor its `Cause:` line starts with `at ` or is `...`.
    line.startsWith("at ") || line == "..."

  private def formatterOf(text: String): Option[IndentedText] = Some(IndentedText(text, text, 0))
}

/** The kind of closing event that ended a suite or test with a failure, and what of it only that kind carries. */
private enum FailureEnding {
  case TestFailed(analysis: IndexedSeq[String])
  case TestCanceled
  case SuiteAborted
}
