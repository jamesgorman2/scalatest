package mill.scalatest

import mill.api.Logger
import org.scalatest.mill.output.lines.PlainTextDecoder

import scala.util.matching.Regex

/**
 * Calls `onTaskFailure` each time Mill's progress header shows that a task has failed. Mill updates the header when a
 * task starts or ends, so one failure can cause several calls.
 *
 * This class is in `mill.scalatest` so that it can override Mill's `private[mill]` prompt.
 */
final class FailureSignallingLogger(log: Logger, onTaskFailure: () => Unit) extends DelegatingLogger(log) {

  override private[mill] val prompt: Logger.Prompt = new FailureSignallingLogger.Prompt(log.prompt, onTaskFailure)
}

private object FailureSignallingLogger {

  // Mill does not document the text of its header. An example is `3/8, 5 left, 1 failing`, with a coloured failure count.
  // After the last task ends, the header can be `8/8, 1 FAILED`. That does not need to match, because Mill has already
  // set a `failing` header.
  private val failingTasks: Regex = ", [1-9][0-9]* failing$".r

  private final class Prompt(parent: Logger.Prompt, onTaskFailure: () => Unit) extends DelegatingPrompt(parent) {

    override private[mill] def setPromptHeaderPrefix(s: String): Unit = {
      if (failingTasks.findFirstIn(PlainTextDecoder.withoutEscapeSequences(s)).isDefined) onTaskFailure()
      parent.setPromptHeaderPrefix(s)
    }
  }
}
