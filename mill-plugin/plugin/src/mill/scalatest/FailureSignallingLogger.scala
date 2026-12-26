package mill.scalatest

import mill.api.Logger
import org.scalatest.mill.output.lines.PlainTextDecoder

import scala.util.matching.Regex

/**
 * While an evaluation runs, call `onTaskFailure` each time Mill sets a progress header that counts a failed task. Mill
 * sets the header as each task starts and ends.
 *
 * This class is in `mill.scalatest` so that it can override Mill's `private[mill]` prompt.
 */
final class FailureSignallingLogger(log: Logger, onTaskFailure: () => Unit) extends DelegatingLogger(log) {

  override private[mill] val prompt: Logger.Prompt = new FailureSignallingLogger.Prompt(log.prompt, onTaskFailure)
}

private object FailureSignallingLogger {

  // Mill does not document its header's text. It reads `3/8, 5 left, 1 failing`, with the count of failures coloured.
  // Once all tasks have ended it can read `8/8, 1 FAILED`, which need not match, as a `failing` header came before it.
  private val failingTasks: Regex = ", [1-9][0-9]* failing$".r

  private final class Prompt(parent: Logger.Prompt, onTaskFailure: () => Unit) extends DelegatingPrompt(parent) {

    override private[mill] def setPromptHeaderPrefix(s: String): Unit = {
      if (failingTasks.findFirstIn(PlainTextDecoder.withoutEscapeSequences(s)).isDefined) onTaskFailure()
      parent.setPromptHeaderPrefix(s)
    }
  }
}
