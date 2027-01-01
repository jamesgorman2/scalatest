package org.scalatest.mill

import java.io.InputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import mill.api.Logger
import mill.api.SystemStreams
import mill.internal.JsonArrayLogger
import mill.internal.MultiLogger
import mill.internal.PrefixLogger
import mill.internal.PromptLogger
import mill.scalatest.EvaluationPrompt
import scala.concurrent.duration.Duration
import scala.concurrent.duration.DurationInt
import scala.concurrent.duration.FiniteDuration

/**
 * Mill's own console logger, which writes to memory. The text of Mill's prompt changes only when the test moves the time. Mill
 * can write the same text again after other output, and it clears the prompt while the prompt is paused. Close this after the
 * test, to end Mill's threads.
 */
final class MillsConsole(terminal: Terminal = Terminal.withTickerOff, debugOutput: Boolean = false) extends AutoCloseable {

  import MillsConsole.*

  private val stdout = new ConsoleRecording

  private val stderr = new ConsoleRecording

  @volatile private var currentTime: FiniteDuration = Duration.Zero

  private var markersWritten: Int = 0

  private var isClosed: Boolean = false

  /** The streams that Mill's logger writes to. A write to them does not pass through the logger. */
  val streams: SystemStreams = new SystemStreams(
    new PrintStream(stdout, true, StandardCharsets.UTF_8),
    new PrintStream(stderr, true, StandardCharsets.UTF_8),
    InputStream.nullInputStream()
  )

  private val chromeProfile: os.Path = os.temp(prefix = "mill-chrome-profile-", deleteOnExit = false)

  private val promptLogger: PromptLogger = new PromptLogger(
    colored = false,
    enableTicker = terminal.hasTicker,
    infoColor = fansi.Attrs.Empty,
    warnColor = fansi.Attrs.Empty,
    errorColor = fansi.Attrs.Empty,
    successColor = fansi.Attrs.Empty,
    highlightColor = fansi.Attrs.Empty,
    systemStreams0 = streams,
    debugEnabled = debugOutput,
    titleText = title,
    terminalDimsCallback = () => Some((terminal.size.map((width, _) => width), terminal.size.map((_, height) => height))),
    currentTimeMillis = () => currentTime.toMillis,
    autoUpdate = false,
    chromeProfileLogger = new JsonArrayLogger.ChromeProfile(chromeProfile)
  )

  /** The log of `scalatest/test`, with the loggers that Mill puts around its console logger. */
  val log: Logger = {
    // Mill's own base logger is also an anonymous subclass of `PrefixLogger`.
    val baseLogger = new PrefixLogger(promptLogger, Nil) {}
    val commandLogger = PrefixLogger(baseLogger, commandKey, keySuffix = "/1", message = "scalatest/test", noPrefix = true)
    new MultiLogger(commandLogger, Logger.DummyLogger, streams.in)
  }

  def whileScalatestTestRuns[A](command: => A): A = EvaluationPrompt.whileExclusiveCommandRuns(log)(command)

  /** Moves Mill's time forward, and then redraws its prompt if it has changed. */
  def advance(duration: FiniteDuration): Unit = {
    currentTime += duration
    if (terminal.isLive) promptLogger.refreshPrompt()
  }

  /**
   * Moves Mill's time forward by a second. Mill shows a line that is added to its prompt, and hides one that is removed, 250 ms
   * later. After a second its header changes too, so Mill always redraws the prompt.
   */
  def showPromptChanges(): Unit = advance(1.second)

  def stdoutLines: Seq[String] = {
    awaitEveryWrite()
    linesOf(stdout.writes)
  }

  /** The lines on stderr that are not part of a live prompt. */
  def stderrLines: Seq[String] = {
    awaitEveryWrite()
    linesOf(stderr.writes.filterNot(isPrompt))
  }

  def lines: Seq[String] = stdoutLines ++ stderrLines

  /** The lines of the live prompt as Mill last drew it, with any colour. The first is Mill's header. */
  def promptLines: Seq[String] = {
    awaitEveryWrite()
    stderr.writes.findLast(isPrompt).toSeq.flatMap(withoutCursorControls(_).linesIterator)
  }

  def close(): Unit =
    if (!isClosed) {
      awaitEveryWrite()
      isClosed = true
      promptLogger.close()
      os.remove(chromeProfile)
    }

  /**
   * A thread of Mill's logger copies each write to the user's console, in order. This waits until that thread has copied
   * everything that was written before this call.
   */
  private def awaitEveryWrite(): Unit =
    if (!isClosed) {
      markersWritten += 1
      promptLogger.streams.out.print(marker)
      promptLogger.streams.out.flush()
      stdout.awaitText(_.count(_ == marker) == markersWritten)
    }
}

object MillsConsole {

  private val title: String = "mill scalatest/test"

  private val commandKey: Seq[String] = Seq("1")

  private val commandPrefix: String = "^1\\] ?"

  private val marker: Char = '\u0000'

  private val cursorControl: String = "\u001b\\[[0-9]*[A-DJK]"

  private val clearToEndOfScreen: String = "\u001b[0J"

  private def isPrompt(write: String): Boolean = write.endsWith(clearToEndOfScreen)

  private def withoutCursorControls(text: String): String = text.replaceAll(cursorControl, "")

  /** Removes what Mill adds to the lines that `scalatest/test` writes, such as the prefix `1] `. */
  private def linesOf(writes: Seq[String]): Seq[String] =
    withoutCursorControls(writes.mkString).filterNot(_ == marker).linesIterator.map(_.replaceFirst(commandPrefix, "")).toSeq
}
