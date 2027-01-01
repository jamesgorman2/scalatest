package mill.scalatest

import mill.api.Logger
import org.scalatest.mill.output.ProgressLine

/**
 * Adds the progress line to the prompt of `log`, as a line that belongs to no task. Mill clears every line of its prompt
 * when an evaluation ends, including a nested one, so this then adds the progress line again. Give this logger to each
 * nested evaluation that the progress line must outlive.
 *
 * This logger's lock comes before the lock of Mill's prompt. Code that holds this logger's lock must not take any other lock
 * of `scalatest/test`.
 *
 * This class is in `mill.scalatest` so that it can override Mill's `private[mill]` prompt.
 */
final class ProgressLineLogger(log: Logger) extends DelegatingLogger(log) with ProgressLine {

  private val promptWithProgressLine = new ProgressLineLogger.Prompt(log.prompt)

  override private[mill] val prompt: Logger.Prompt = promptWithProgressLine

  def show(text: String): Unit = promptWithProgressLine.show(text)

  def remove(): Unit = promptWithProgressLine.remove()
}

private object ProgressLineLogger {

  // Mill sorts its prompt's lines by key, and hides the last ones on a short terminal. A task's key starts with a digit.
  // This key starts with a colour reset, whose escape character sorts before every digit, so this line is first. Mill does not
  // show the colour reset, or count it towards the line's width.
  private val key: Seq[String] = Seq("\u001b[0mscalatest")

  private final class Prompt(parent: Logger.Prompt) extends DelegatingPrompt(parent) {

    private var latestText: Option[String] = None

    def show(text: String): Unit =
      synchronized {
        // Mill waits 250 ms before it shows a line that is added to its prompt, so a new text must not add the line again.
        if (latestText.isEmpty) add(text) else parent.setPromptDetail(key, text)
        latestText = Some(text)
      }

    def remove(): Unit =
      synchronized {
        latestText = None
        parent.removePromptLine(key, message = "")
      }

    override private[mill] def clearPromptStatuses(): Unit =
      synchronized {
        parent.clearPromptStatuses()
        latestText.foreach(add)
      }

    private def add(text: String): Unit = {
      parent.setPromptLine(key, keySuffix = "", message = "")
      parent.setPromptDetail(key, text)
    }
  }
}
