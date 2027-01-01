package mill.scalatest

import mill.api.Logger

import scala.annotation.tailrec
import scala.util.control.NonFatal

/**
 * Finds out if Mill redraws its prompt in place on the user's console. Mill does so where its ticker is on and the width of
 * the user's terminal is known. Only `mill.internal.PromptLogger` can say if the width is known, and `mill.internal` is not
 * on a build's compile class path, so this uses reflection.
 *
 * This object is in `mill.scalatest` so that it can read Mill's `private[mill]` prompt.
 */
object LivePrompt {

  /** Returns false if this cannot find the answer, such as where Mill has changed its loggers. */
  def isDrawnBy(log: Logger): Boolean =
    try {
      log.prompt.enableTicker && knowsTerminalWidth(log)
    } catch {
      case NonFatal(_) | _: LinkageError => false
    }

  @tailrec
  private def knowsTerminalWidth(logger: AnyRef): Boolean =
    wrappedLogger(logger) match {
      case Some(wrapped) => knowsTerminalWidth(wrapped)
      case None => logger.getClass.getMethod("isInteractive").invoke(logger).asInstanceOf[Boolean]
    }

  // The fields of `mill.internal.MultiLogger` and `mill.internal.PrefixLogger` that lead to the `PromptLogger`. Mill makes
  // anonymous subclasses of its loggers, so a logger's class name does not say which of them it is.
  private val wrappedLoggerFields: Set[String] = Set("logger1", "logger0")

  private def wrappedLogger(logger: AnyRef): Option[AnyRef] =
    logger.getClass.getMethods
      .find(method => wrappedLoggerFields.contains(method.getName) && method.getParameterCount == 0)
      .map(_.invoke(logger))
}
