package mill.scalatest

import java.io.ByteArrayOutputStream
import mill.api.Logger
import org.scalatest.consolidation.CapturedIO
import org.scalatest.mill.output.CapturePeriod
import org.scalatest.mill.output.lines.{ LineSplitter, PlainTextDecoder }
import org.scalatest.mill.output.tasks.{ PromptKey, TaskLabel, TaskOutputNodes }

import scala.collection.concurrent.TrieMap

/**
 * Capture the task output of a nested evaluation into the node of the task that wrote it, and leave the log level,
 * colours and progress to `log`. Drop task output written once `period` is over, and Mill's
 * `[error] <label> task failed` line. Output written to `unprefixedStreams` is not captured.
 *
 * This class is in `mill.scalatest` so that it can override Mill's `private[mill]` prompt.
 */
final class CapturingLogger(log: Logger, nodes: TaskOutputNodes, decoder: PlainTextDecoder, period: CapturePeriod) extends DelegatingLogger(log) {

  override private[mill] val prompt: Logger.Prompt = new CapturingLogger.Prompt(log.prompt, nodes, decoder, period)
}

private object CapturingLogger {

  private final class Prompt(parent: Logger.Prompt, nodes: TaskOutputNodes, decoder: PlainTextDecoder, period: CapturePeriod) extends DelegatingPrompt(parent) {

    private val labels = TrieMap.empty[PromptKey, TaskLabel]

    override private[mill] def setPromptLine(key: Seq[String], keySuffix: String, message: String): Unit = {
      labels.update(PromptKey(key), TaskLabel(message))
      parent.setPromptLine(key, keySuffix, message)
    }

    override private[mill] def logPrefixedLine(key: Seq[String], logMsg: ByteArrayOutputStream, logToOut: Boolean): Unit = {
      val promptKey = PromptKey(key)
      val lines     = LineSplitter.split(logMsg.toByteArray).map(decoder.decode)
      if (!isTaskFailedLine(promptKey, lines)) {
        val node = nodes.of(promptKey.leadingKeys.flatMap(labels.get))
        period.capture(lines.foreach(line => node.add(captured(logToOut, line))))
      }
    }

    private def isTaskFailedLine(key: PromptKey, lines: Seq[String]): Boolean =
      lines match {
        case Seq(line) => labels.get(key).exists(label => line.stripLineEnd == s"[error] ${ label.value } task failed")
        case _         => false
      }

    private def captured(toStdout: Boolean, text: String): CapturedIO =
      if (toStdout)
        CapturedIO.Stdout(text)
      else
        CapturedIO.Stderr(text)
  }
}
