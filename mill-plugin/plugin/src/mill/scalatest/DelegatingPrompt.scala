package mill.scalatest

import java.io.ByteArrayOutputStream
import mill.api.Logger

/**
 * A prompt that passes every member to `parent`. A prompt of this package overrides only the members it changes.
 *
 * Not API: in this package only to implement Mill's `private[mill]` prompt members.
 */
abstract class DelegatingPrompt(parent: Logger.Prompt) extends Logger.Prompt {

  def logLock[T](block: => T): T = parent.logLock(block)

  override private[mill] def setPromptDetail(key: Seq[String], s: String): Unit = parent.setPromptDetail(key, s)

  override private[mill] def logPrefixedLine(key: Seq[String], logMsg: ByteArrayOutputStream, logToOut: Boolean): Unit =
    parent.logPrefixedLine(key, logMsg, logToOut)

  override private[mill] def setPromptLine(key: Seq[String], keySuffix: String, message: String): Unit = parent.setPromptLine(key, keySuffix, message)

  override private[mill] def setPromptHeaderPrefix(s: String): Unit = parent.setPromptHeaderPrefix(s)

  override private[mill] def clearPromptStatuses(): Unit = parent.clearPromptStatuses()

  override private[mill] def removePromptLine(key: Seq[String], message: String): Unit = parent.removePromptLine(key, message)

  override private[mill] def withPromptPaused[T](t: => T): T = parent.withPromptPaused(t)

  override private[mill] def withPromptUnpaused[T](t: => T): T = parent.withPromptUnpaused(t)

  override private[mill] def beginChromeProfileEntry(text: String): Unit = parent.beginChromeProfileEntry(text)

  override private[mill] def endChromeProfileEntry(): Unit = parent.endChromeProfileEntry()

  override private[mill] def logBeginChromeProfileEntry(message: String, timestamp: Long): Unit = parent.logBeginChromeProfileEntry(message, timestamp)

  override private[mill] def logEndChromeProfileEntry(timestamp: Long): Unit = parent.logEndChromeProfileEntry(timestamp)

  def debugEnabled: Boolean = parent.debugEnabled

  override private[mill] def enableTicker: Boolean = parent.enableTicker

  override private[mill] def waitMessageNeedsLabel: Boolean = parent.waitMessageNeedsLabel

  def infoColor(s: String): String = parent.infoColor(s)

  def warnColor(s: String): String = parent.warnColor(s)

  def errorColor(s: String): String = parent.errorColor(s)

  def successColor(s: String): String = parent.successColor(s)

  override def highlightColor(s: String): String = parent.highlightColor(s)

  def colored: Boolean = parent.colored
}
