package org.scalatest.mill

import org.scalatest.consolidation.CapturedLine
import scala.collection.concurrent.TrieMap

/**
 * Handles one nested evaluation's prompt calls. Captures each write against the node of the task that made it, except
 * Mill's line reporting that the task failed, which it drops.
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
      case Seq(line) => labels.get(key).exists(label => NestedTaskLines.textWithoutLineEnding(line) == s"[error] ${ label.value } task failed")
      case _ => false
    }

  // Uses the longest leading key whose label is a task's: a Task.fork.async logger writes under `<task key>-<label>`, and
  // its prompt line records a label that is not a task.
  private def nodeOfTheTaskWritingUnder(key: PromptKey): OutputNode =
    key.leadingKeys.iterator.flatMap(labels.get).find(taskNodes.holds).fold(OutputNode.Root)(taskNodes.of)
}

private object NestedTaskLines {

  private def textWithoutLineEnding(line: CapturedLine): String = {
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
