package mill.scalatest

import java.io.ByteArrayOutputStream
import mill.api.Logger
import mill.api.SystemStreams
import org.scalatest.mill.LineStream
import org.scalatest.mill.NestedTaskLines
import org.scalatest.mill.PromptKey
import org.scalatest.mill.TaskLabel
import org.scalatest.mill.TaskWrite
import scala.collection.immutable.ArraySeq

/**
 * The logger of one nested evaluation, over the test command's own log. A nested task's logger writes through this
 * logger's prompt, which differs from Mill's prompt in two members:
 *  - `logPrefixedLine` passes the write to `nestedTaskLines` instead of Mill's prompt.
 *  - `setPromptLine` passes the task's label to `nestedTaskLines` as well as to Mill's prompt.
 *
 * `withRedirectOutToErr` and `withOutStream` return this logger. A logger returned by the test command's log would
 * write through that log's prompt, so its lines would not be captured.
 *
 * Every other member delegates to the test command's log, so Mill's log level, colours and progress summary are
 * unchanged. A nested task's `unprefixedStreams` write straight to the test command's log's `unprefixedStreams`, not
 * through `logPrefixedLine`, so they are not captured.
 *
 * Not API: in this package only to implement Mill's `private[mill]` logger members.
 */
final class CapturingLogger(log: Logger, nestedTaskLines: NestedTaskLines) extends Logger {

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

  override private[mill] val prompt: Logger.Prompt = new CapturingLogger.CapturingPrompt(log.prompt, nestedTaskLines)
}

private object CapturingLogger {

  private final class CapturingPrompt(millsPrompt: Logger.Prompt, nestedTaskLines: NestedTaskLines) extends Logger.Prompt {

    override private[mill] def setPromptLine(key: Seq[String], keySuffix: String, message: String): Unit = {
      nestedTaskLines.promptLineSet(PromptKey(key), TaskLabel(message))
      millsPrompt.setPromptLine(key, keySuffix, message)
    }

    // Mill resets `logMsg` once this returns, so the write holds a copy of its bytes.
    override private[mill] def logPrefixedLine(key: Seq[String], logMsg: ByteArrayOutputStream, logToOut: Boolean): Unit =
      nestedTaskLines.taskWrote(PromptKey(key), TaskWrite(ArraySeq.unsafeWrapArray(logMsg.toByteArray), streamOf(logToOut)))

    private def streamOf(logToOut: Boolean): LineStream =
      if (logToOut)
        LineStream.Stdout
      else
        LineStream.Stderr

    def logLock[T](block: => T): T = millsPrompt.logLock(block)

    override private[mill] def setPromptDetail(key: Seq[String], s: String): Unit = millsPrompt.setPromptDetail(key, s)

    override private[mill] def setPromptHeaderPrefix(s: String): Unit = millsPrompt.setPromptHeaderPrefix(s)

    override private[mill] def clearPromptStatuses(): Unit = millsPrompt.clearPromptStatuses()

    override private[mill] def removePromptLine(key: Seq[String], message: String): Unit = millsPrompt.removePromptLine(key, message)

    override private[mill] def withPromptPaused[T](t: => T): T = millsPrompt.withPromptPaused(t)

    override private[mill] def withPromptUnpaused[T](t: => T): T = millsPrompt.withPromptUnpaused(t)

    override private[mill] def beginChromeProfileEntry(text: String): Unit = millsPrompt.beginChromeProfileEntry(text)

    override private[mill] def endChromeProfileEntry(): Unit = millsPrompt.endChromeProfileEntry()

    override private[mill] def logBeginChromeProfileEntry(message: String, timestamp: Long): Unit = millsPrompt.logBeginChromeProfileEntry(message, timestamp)

    override private[mill] def logEndChromeProfileEntry(timestamp: Long): Unit = millsPrompt.logEndChromeProfileEntry(timestamp)

    def debugEnabled: Boolean = millsPrompt.debugEnabled

    override private[mill] def enableTicker: Boolean = millsPrompt.enableTicker

    override private[mill] def waitMessageNeedsLabel: Boolean = millsPrompt.waitMessageNeedsLabel

    def infoColor(s: String): String = millsPrompt.infoColor(s)

    def warnColor(s: String): String = millsPrompt.warnColor(s)

    def errorColor(s: String): String = millsPrompt.errorColor(s)

    def successColor(s: String): String = millsPrompt.successColor(s)

    override def highlightColor(s: String): String = millsPrompt.highlightColor(s)

    def colored: Boolean = millsPrompt.colored
  }
}
