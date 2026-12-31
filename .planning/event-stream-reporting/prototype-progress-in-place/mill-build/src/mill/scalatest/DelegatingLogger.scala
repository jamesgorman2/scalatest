package mill.scalatest

import mill.api.Logger
import mill.api.SystemStreams

/**
 * Delegate every member except `prompt` to `log`.
 *
 * Do not override `withRedirectOutToErr` or `withOutStream`: their defaults return this logger, which keeps a
 * subclass's prompt.
 *
 * This class is in `mill.scalatest` so that it can override Mill's `private[mill]` members.
 */
abstract class DelegatingLogger(log: Logger) extends Logger {

  def streams: SystemStreams = log.streams

  override private[mill] def unprefixedStreams: SystemStreams = log.unprefixedStreams

  override private[mill] def logKey: Seq[String] = log.logKey

  override private[mill] def message: String = log.message

  override private[mill] def keySuffix: String = log.keySuffix

  override private[mill] def redirectOutToErr: Boolean = log.redirectOutToErr

  def info(s: String): Unit = log.info(s)

  def debug(s: String): Unit = log.debug(s)

  def warn(s: String): Unit = log.warn(s)

  def error(s: String): Unit = log.error(s)

  def ticker(s: String): Unit = log.ticker(s)
}
