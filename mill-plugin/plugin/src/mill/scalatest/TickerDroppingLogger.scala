package mill.scalatest

import mill.api.Logger

/**
 * A task's log with its ticker dropped. Mill's test queue names the test class each worker runs through its log's
 * `ticker`, and a logger that Mill builds over this one, such as a `Task.fork.async` body's, through the prompt's
 * `setPromptDetail`. Dropping both keeps test class names off Mill's console. Every other member delegates to `log`, so
 * the lines written through this logger are the task's own output.
 *
 * Not API: in this package only to implement Mill's `private[mill]` logger members.
 */
final class TickerDroppingLogger(log: Logger) extends DelegatingLogger(log) {

  override def ticker(s: String): Unit = ()

  override private[mill] val prompt: Logger.Prompt = new TickerDroppingLogger.TickerDroppingPrompt(log.prompt)
}

private object TickerDroppingLogger {

  private final class TickerDroppingPrompt(parent: Logger.Prompt) extends DelegatingPrompt(parent) {

    override private[mill] def setPromptDetail(key: Seq[String], s: String): Unit = ()
  }
}
