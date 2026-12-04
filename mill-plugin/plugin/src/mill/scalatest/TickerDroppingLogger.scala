package mill.scalatest

import mill.api.Logger

/**
 * A task's log with its ticker dropped. Mill's test queue names each worker's current test class through the log's
 * `ticker`. A logger Mill builds over this one, such as a `Task.fork.async` body's, names it through the prompt's
 * `setPromptDetail` instead. Dropping both keeps test class names off Mill's console. The rest passes through to `log`
 * as `DelegatingLogger` passes it, so the lines written through this logger are the task's own output.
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
