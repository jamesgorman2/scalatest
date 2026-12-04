package mill.scalatest

import mill.api.Logger
import mill.api.SystemStreams

/**
 * A logger that passes every member except `prompt` to `log`. A logger of this package overrides only the members it
 * changes, and gives its own prompt.
 *
 * `withRedirectOutToErr` and `withOutStream` keep Mill's default of returning this logger, so that a logger they return
 * keeps this logger's changes.
 *
 * Not API: in this package only to implement Mill's `private[mill]` logger members.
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
