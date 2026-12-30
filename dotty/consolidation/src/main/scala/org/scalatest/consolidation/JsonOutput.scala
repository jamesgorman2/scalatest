package org.scalatest.consolidation

import org.scalatest.consolidation.ExecutionNodeTree.kind
import org.scalatest.consolidation.ExecutionNodeTree.ownScopesAndTests
import org.scalatest.consolidation.JsonValues.*
import org.scalatest.consolidation.testresults.state.*
import org.scalatest.consolidation.testresults.state.NodeResultState.{ AbortCause, NotRunReason }
import org.scalatest.events.*

import java.time.Duration

object JsonOutput {
  /** The root's JSON value, which records `outputFilters` under `filteringCharacters` and leaves out the nodes and messages they omit. */
  def rootNode(consolidation: ConsolidatedTestResultState, outputFilters: Set[OutputFilter]): JsonValue = {
    val nodeTreeFilter = new NodeTreeFilter(outputFilters)
    val attachments = consolidation.attachments
    (
      Vector[Field](
        "kind" -> Some(JsonValue.Text("root")),
        "scalaTestVersion" -> Some(JsonValue.Text(ConsolidatedTestResultState.scalaTestVersion)),
        "buildTool" -> consolidation.buildTool.someJson,
        "moduleSelectors" -> Some(JsonValue.Array(consolidation.selectors.map(_.toJson))),
        "filteringCharacters" -> appliedOutputFiltering(outputFilters)
      ) ++
        (failedField(consolidation.failed) +: outcomeAndFailuresFields(consolidation.outcome, attachments)) ++
        timeFields(consolidation.duration) ++
        Vector[Field](
          "contents" -> Some(JsonValue.Array(consolidation.modules.map(moduleNode(_, nodeTreeFilter)))),
          "output" -> capturedOutputField(attachments)
        )
      ).toJson
  }

  private def appliedOutputFiltering(outputFilters: Set[OutputFilter]): Option[JsonValue] =
    nonEmptyArray(OutputFilter.values.toVector.filter(outputFilters.contains)
      .map(applied => JsonValue.Text(applied.character.toString)))

  private def moduleNode(module: ModuleResultState, nodeTreeFilter: NodeTreeFilter): JsonValue = {
    val attachments = module.attachments
    (
      Vector[Field](
        "kind" -> Some(JsonValue.Text("module")),
        "name" -> Some(JsonValue.Text(module.name.value))
      ) ++
        (failedField(module.failed) +: outcomeAndFailuresFields(module.outcome, attachments)) ++
        timeFields(module.duration) ++
        Vector[Field](
          "contents" -> Some(JsonValue.Array(module.runs.map(runNode(_, nodeTreeFilter)) ++ module.testClassesNotRun.map(testClassNotRunNode))),
          "output" -> capturedOutputField(attachments)
        )
      ).toJson
  }

  private def testClassNotRunNode(notRun: TestClassNotRun): JsonValue = {
    val className = JsonValue.Text(notRun.className.value)
    Vector[Field](
      "kind" -> Some(JsonValue.Text(NodeKind.Suite.word)),
      "name" -> Some(className),
      "suiteId" -> Some(className),
      "location" -> Some(Vector[Field]("className" -> Some(className)).toJson),
      failedField(notRun.failed),
      "outcome" -> Some(outcomeValue(notRun.outcome)),
      "reason" -> reasonOf(notRun.outcome),
      "contents" -> Some(JsonValue.Array(Vector.empty))
    ).toJson
  }

  private def outcomeAndFailuresFields(outcome: Option[NodeResultState], attachments: Attachments): Vector[Field] =
    Vector(
      "outcome" -> outcome.map(outcomeValue),
      "reason" -> outcome.flatMap(reasonOf),
      failuresField(attachments.failures)
    )

  private def failuresField(failures: Vector[String]): Field =
    "failures" -> nonEmptyArray(failures.map(failure => Vector[Field]("message" -> Some(JsonValue.Text(failure))).toJson))

  private def failedField(failed: Boolean): Field = "failed" -> Some(JsonValue.Bool(failed))

  private def capturedOutputField(attachments: Attachments): Option[JsonValue] =
    nonEmptyArray(attachments.output.map(capturedOutputItem))

  private def timeFields(times: TimeRange): Vector[Field] =
    Vector(
      "startedAt" -> times.startedAt.map(_.toJson),
      "endedAt" -> times.endedAt.map(_.toJson),
      "duration" -> times.duration.map(_.toJson)
    )

  private def runNode(run: RunResultState, nodeTreeFilter: NodeTreeFilter): JsonValue = {
    val start = run.start
    val abort = run.outcome.collect { case NodeResultState.Aborted(reported: AbortCause.Reported) => reported }

    Vector[Field](
      "kind" -> Some(JsonValue.Text("run")),
      "number" -> Some(JsonValue.Integer(run.number.value.toLong)),
      "forkGroup" -> run.worker.map(worker => JsonValue.Integer(worker.forkGroup.position.toLong)),
      "testCount" -> start.map(_.testCount).filter(_ != 0).map(count => JsonValue.Integer(count.toLong)),
      "configMap" -> start.map(_.configMap.toJson),
      "discovery" -> run.discovery.map(discoveryValue),
      failedField(run.failed),
      "outcome" -> run.outcome.map(outcomeValue),
      "reason" -> run.outcome.flatMap(runReasonOf),
      failuresField(run.failures),
      "message" -> abort.flatMap(_.message).map(JsonValue.Text(_)),
      "throwable" -> abort.flatMap(_.throwable).map(throwableRecord),
      "startedAt" -> run.duration.startedAt.map(_.toJson),
      "endedAt" -> run.duration.endedAt.map(_.toJson),
      "duration" -> run.reportedDuration.map(_.toJson),
      "summary" -> run.summary.map(_.toJson),
      "contents" -> Some(
        JsonValue.Array(
          run.suites
            .map(nodeTreeFilter.filtered)
            .collect(toJsonValue)
        )
      ),
      "output" -> nonEmptyArray(nodeTreeFilter.filtered(run.output).map(runOutputItem))
    ).toJson

  }

  private val toJsonValue: PartialFunction[FilteredNode, JsonValue] = {
    case kept: FilteredNode.Kept =>
      val node = kept.node
      val threadName = node.threadName
      val ending = node.outcome.flatMap(failureEndingOf)

      Vector[Field](
        "kind" -> Some(JsonValue.Text(node.kind.word)),
        "name" -> Some(JsonValue.Text(node.name)),
        "label" -> labelOf(node).map(JsonValue.Text(_)),
        "suiteId" -> suiteIdOf(node).map(suiteId => JsonValue.Text(suiteId.value)),
        "location" -> locationOf(node),
        failedField(node.failed),
        "outcome" -> node.outcome.map(outcomeValue),
        "reason" -> node.outcome.flatMap(reasonOf),
        "message" -> ending.map((message, _) => JsonValue.Text(message)),
        "throwable" -> ending.flatMap((_, throwable) => throwable).map(throwableRecord),
        "startedAt" -> node.duration.startedAt.map(_.toJson),
        "endedAt" -> node.duration.endedAt.map(_.toJson),
        "duration" -> durationOf(node).map(_.toJson),
        "threadName" -> threadName.map(JsonValue.Text(_)),
        "contents" -> Some(JsonValue.Array(kept.children.collect(toJsonValue))),
        "output" -> nonEmptyArray(kept.shownMessages.map(placed => messageItem(placed.message, threadName)))
      ).toJson

  }

  private def labelOf(node: ExecutionNode): Option[String] =
    node match {
      case _: SuiteState     => None
      case scope: ScopeState => Some(scope.label)
      case test: TestState   => Some(test.label)
    }

  private def suiteIdOf(node: ExecutionNode): Option[SuiteId] =
    node match {
      case suite: SuiteState => Some(suite.suiteId)
      case _                 => None
    }

  private def eventLocationOf(node: ExecutionNode): Option[Location] =
    node match {
      case _: SuiteState     => None
      case scope: ScopeState => scope.location
      case test: TestState   => test.location
    }

  private def locationOf(node: ExecutionNode): Option[JsonValue] =
    node match {
      case suite: SuiteState => Some(suiteLocation(suite))
      case _                 => eventLocationOf(node).flatMap(_.someJson)
    }

  // A suite's or test's closing event carries its duration. A scope's carries none, and a node without a closing event
  // has its duration measured up to when it was aborted.
  private def durationOf(node: ExecutionNode): Option[Duration] =
    node match {
      case _: ScopeState                                          => node.duration.duration
      case _ if node.outcome.exists(isAbortedWithoutClosingEvent) => node.duration.duration
      case _                                                      => node.reportedDuration
    }

  private def isAbortedWithoutClosingEvent(outcome: NodeResultState): Boolean =
    outcome match {
      case NodeResultState.Aborted(cause) => cause.hasNoClosingEvent
      case _                              => false
    }

  /** The message and throwable of the `TestFailed`, `TestCanceled` or `SuiteAborted` that closed a node. */
  private def failureEndingOf(outcome: NodeResultState): Option[(String, Option[DecodedThrowable])] =
    outcome match {
      case NodeResultState.Failed(message, throwable, _)                          => Some((message, throwable))
      case NodeResultState.Canceled(message, throwable)                           => Some((message, throwable))
      case NodeResultState.Aborted(AbortCause.Reported(Some(message), throwable)) => Some((message, throwable))
      case _                                                                      => None
    }

  private def outcomeValue(outcome: NodeResultState): JsonValue =
    JsonValue.Text(
      outcome match {
        case NodeResultState.Succeeded                          => "succeeded"
        case _: NodeResultState.Failed                          => "failed"
        case NodeResultState.Ignored                            => "ignored"
        case NodeResultState.Pending                            => "pending"
        case _: NodeResultState.Canceled                        => "canceled"
        case _: NodeResultState.Aborted                         => "aborted"
        case NodeResultState.NotRun(NotRunReason.Other)         => "aborted"
        case _: NodeResultState.NotRun                          => "notRun"
        case NodeResultState.Stopped                            => "stopped"
        case NodeResultState.NoTestsMatched                     => "noTestsMatched"
      }
    )

  private def reasonOf(outcome: NodeResultState): Option[JsonValue] =
    outcome match {
      case NodeResultState.NotRun(NotRunReason.HaltOnFailure) => Some(JsonValue.Text("haltOnFailure"))
      case NodeResultState.NotRun(NotRunReason.CouldNotStart) => Some(JsonValue.Text("couldNotStart"))
      case NodeResultState.NotRun(NotRunReason.RunStopped)    => Some(JsonValue.Text("runStopped"))
      case NodeResultState.NotRun(NotRunReason.Other)         => Some(JsonValue.Text("notRun"))
      case NodeResultState.Aborted(AbortCause.NotEnded)       => Some(JsonValue.Text("notEnded"))
      case _                                                  => None
    }

  private def runReasonOf(outcome: NodeResultState): Option[JsonValue] =
    outcome match {
      case NodeResultState.Aborted(AbortCause.RunNotEnded | AbortCause.NoWorkerResult | AbortCause.NodeNotClosed) => Some(JsonValue.Text("processFailed"))
      case _                                                                                                      => reasonOf(outcome)
    }

  private def discoveryValue(discovery: TimeRange): JsonValue =
    Vector(
      "startedAt" -> discovery.startedAt.map(_.toJson),
      "duration" -> discovery.duration.map(_.toJson)
    ).toJson

  private def suiteLocation(suite: SuiteState): JsonValue = {
    // A suite's events name no file, so its location takes the file its scopes and tests share.
    val locations = suite.ownScopesAndTests.flatMap(eventLocationOf)
    val files = locations.map(_.fileFields).distinct
    val sharedFile = files match {
      case Vector(file) if file.nonEmpty => file
      case _                             => Vector.empty
    }
    (("className" -> Some(JsonValue.Text(suite.className.value))) +: sharedFile).toJson
  }

  private def runOutputItem(output: RunOutput): JsonValue =
    output match {
      case RunOutput.Provided(message) => messageItem(message, nodeThreadName = None)
      case RunOutput.Captured(line)    => capturedOutputItem(line)
    }

  private def messageItem(message: Message, nodeThreadName: Option[String]): JsonValue =
    Vector[Field](
      "kind" -> Some(JsonValue.Text(message.kind.word)),
      "message" -> Some(JsonValue.Text(message.text)),
      "at" -> message.at.someJson,
      "location" -> message.location.flatMap(_.someJson),
      "throwable" -> message.throwable.map(throwableRecord),
      "threadName" -> Option.when(!nodeThreadName.contains(message.threadName))(JsonValue.Text(message.threadName))
    ).toJson

  private enum ThrowableEntry {
    case Recorded(id: Int, throwable: DecodedThrowable)
    case Ref(id: Int)
  }

  private final case class ThrowableVisit(pending: List[DecodedThrowable], ids: Map[DecodedThrowable, Int]) {

    def next: Option[(ThrowableEntry, ThrowableVisit)] =
      pending match {
        case Nil             =>
          None
        case current :: rest =>
          // `DecodedThrowable` compares by identity, so only the same throwable seen again becomes a ref.
          ids.get(current) match {
            case Some(id) => Some(ThrowableEntry.Ref(id) -> copy(pending = rest))
            case None     => Some(firstVisitTo(current, rest))
          }
      }

    private def firstVisitTo(throwable: DecodedThrowable, rest: List[DecodedThrowable]): (ThrowableEntry, ThrowableVisit) = {
      val id = ids.size + 1
      val linked = throwable.cause.toList ::: throwable.suppressed.toList
      ThrowableEntry.Recorded(id, throwable) -> ThrowableVisit(linked ::: rest, ids.updated(throwable, id))
    }
  }

  private def throwableRecord(throwable: DecodedThrowable): JsonValue =
    // Neither `entriesInVisitOrder` nor `recordOf` recurses, so a cause chain too long to recurse over is still written.
    recordOf(entriesInVisitOrder(throwable))

  private def entriesInVisitOrder(throwable: DecodedThrowable): Vector[ThrowableEntry] =
    Iterator.unfold(ThrowableVisit(List(throwable), Map.empty))(_.next).toVector

  private def recordOf(entries: Vector[ThrowableEntry]): JsonValue =
    entries.foldRight(List.empty[JsonValue])(withEntryWritten).head

  private def withEntryWritten(entry: ThrowableEntry, written: List[JsonValue]): List[JsonValue] =
    entry match {
      case ThrowableEntry.Ref(id)                 =>
        Vector[Field]("ref" -> Some(JsonValue.Integer(id.toLong))).toJson :: written
      case ThrowableEntry.Recorded(id, throwable) =>
        // Entries were visited depth-first and are written last to first, so `written` starts with the record of this
        // throwable's cause, then those of its suppressed throwables.
        val (causes, afterCauses) = written.splitAt(throwable.cause.size)
        val (suppressed, rest) = afterCauses.splitAt(throwable.suppressed.size)
        recordedThrowable(id, throwable, causes.headOption, suppressed.toVector) :: rest
    }

  private def recordedThrowable(id: Int, throwable: DecodedThrowable, cause: Option[JsonValue], suppressed: Vector[JsonValue]): JsonValue =
    Vector[Field](
      "id" -> Some(JsonValue.Integer(id.toLong)),
      "className" -> Some(JsonValue.Text(throwable.className)),
      "message" -> throwable.message.map(JsonValue.Text(_)),
      "location" -> throwable.stackDepth.flatMap(failedCodeLocation),
      "stackTrace" -> Option.when(throwable.stackDepth.isEmpty)(JsonValue.Array(throwable.stackTrace.toVector.map(_.toJson))),
      "cause" -> cause,
      "suppressed" -> nonEmptyArray(suppressed)
    ).toJson


  private def failedCodeLocation(stackDepth: DecodedStackDepth): Option[JsonValue] = {
    val fields = Vector[Field](
      fileField(stackDepth.fileName, stackDepth.filePathname),
      "lineNumber" -> stackDepth.lineNumber.map(line => JsonValue.Integer(line.toLong))
    )
    Option.when(fields.exists((_, value) => value.nonEmpty))(fields.toJson)
  }

  private def capturedOutputItem(line: CapturedIO): JsonValue = {
    val (stream, text) = line match {
      case CapturedIO.Stdout(text) => ("stdout", text)
      case CapturedIO.Stderr(text) => ("stderr", text)
    }

    Vector[Field](
      "kind" -> Some(JsonValue.Text("stdio")),
      "stream" -> Some(JsonValue.Text(stream)),
      "text" -> Some(JsonValue.Text(text))
    ).toJson

  }

  private def nonEmptyArray(items: Vector[JsonValue]): Option[JsonValue] = Option.when(items.nonEmpty)(JsonValue.Array(items))
}
