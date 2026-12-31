package mill.scalatest

import mill.api.Logger

/**
 * Drop the ticker of `log` and the prompt detail of any logger that Mill builds over it. Mill would otherwise show each
 * worker's current test class on its console.
 *
 * This class is in `mill.scalatest` so that it can override Mill's `private[mill]` members.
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
