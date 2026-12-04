package org.scalatest.mill

import org.scalatest.consolidation.CapturedLine
import scala.collection.concurrent.TrieMap

/**
 * One nested evaluation's prompt calls, given as plain values. Names the task that made each write, drops Mill's line
 * reporting that a task failed, and hands every other write, with its node, to `capture`.
 */
private[mill] final class NestedTaskLines(taskNodes: TaskNodes[?], lineText: TaskLineText, capture: TaskOutputCapture) {

  private val labels = TrieMap.empty[PromptKey, TaskLabel]

  /** Records the label of the task whose lines Mill's prompt shows under `key`, replacing any earlier label. */
  def promptLineSet(key: PromptKey, label: TaskLabel): Unit = labels.update(key, label)

  def taskWrote(key: PromptKey, taskWrite: TaskWrite): Unit = {
    val capturedLines = lineText.capturedLinesOf(taskWrite)
    if (!isMillsTaskFailedLine(key, capturedLines)) {
      capture.nestedTaskWrote(key, nodeOfTheTaskWritingUnder(key), capturedLines, taskWrite)
    }
  }

  private def isMillsTaskFailedLine(key: PromptKey, capturedLines: Seq[CapturedLine]): Boolean =
    capturedLines match {
      case Seq(line) => labels.get(key).exists(label => NestedTaskLines.textWithoutTerminator(line) == s"[error] ${ label.value } task failed")
      case _ => false
    }

  // A Task.fork.async logger writes under `<task key>-<label>`, and its own prompt line can record a label that is not a task.
  private def nodeOfTheTaskWritingUnder(key: PromptKey): OutputNode =
    key.leadingKeys.iterator.flatMap(labels.get).find(taskNodes.holds).fold(OutputNode.Root)(taskNodes.of)
}

private object NestedTaskLines {

  private def textWithoutTerminator(line: CapturedLine): String = {
    val text = line match {
      case CapturedLine.Stdout(text) => text
      case CapturedLine.Stderr(text) => text
    }
    if (text.endsWith("\r\n"))
      text.dropRight(2)
    else
      text.stripSuffix("\n")
  }
}
