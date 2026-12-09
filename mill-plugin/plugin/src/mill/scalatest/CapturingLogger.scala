package mill.scalatest

import java.io.ByteArrayOutputStream
import mill.api.Logger
import org.scalatest.mill.LineStream
import org.scalatest.mill.NestedTaskLines
import org.scalatest.mill.PromptKey
import org.scalatest.mill.TaskLabel
import org.scalatest.mill.TaskWrite
import scala.collection.immutable.ArraySeq

/**
 * The logger of one nested evaluation, over the log of an evaluation of `scalatest/test`. A nested task's logger writes through this
 * logger's prompt, which differs from Mill's prompt in two members:
 *  - `logPrefixedLine` passes the write to `nestedTaskLines` instead of Mill's prompt.
 *  - `setPromptLine` passes the task's label to `nestedTaskLines` as well as to Mill's prompt.
 *
 * `withRedirectOutToErr` and `withOutStream` return this logger. A logger returned by that evaluation's log would
 * write through that log's prompt, so its lines would not be captured.
 *
 * Every other member delegates to that evaluation's log, so Mill's log level, colours and progress summary are
 * unchanged. A nested task's `unprefixedStreams` write straight to that evaluation's log's `unprefixedStreams`, not
 * through `logPrefixedLine`, so they are not captured.
 *
 * Not API: in this package only to implement Mill's `private[mill]` logger members.
 */
final class CapturingLogger(log: Logger, nestedTaskLines: NestedTaskLines) extends DelegatingLogger(log) {

  override private[mill] val prompt: Logger.Prompt = new CapturingLogger.CapturingPrompt(log.prompt, nestedTaskLines)
}

private object CapturingLogger {

  private final class CapturingPrompt(millsPrompt: Logger.Prompt, nestedTaskLines: NestedTaskLines) extends DelegatingPrompt(millsPrompt) {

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
  }
}
