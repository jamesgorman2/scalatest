package org.scalatest.mill.eventlog

import org.scalatest.mill.output.lines.LineSplitter

import java.nio.charset.StandardCharsets
import scala.annotation.tailrec
import scala.concurrent.duration.FiniteDuration

/**
 * Tail a log input until closed. After close, read until the stream is exhausted.
 * `tail` will block the current thread.
 *
 * @param input        the log to read
 * @param onLine       callback for each line
 * @param isClosed     whether to stop once the rest of the log is read
 * @param pollInterval pause between attempts to read more bytes from the input
 */
private[mill] final class LogTailer(
  input: EventLogInput,
  onLine: String => Unit,
  isClosed: () => Boolean,
  pollInterval: FiniteDuration
) {

  private val lineSplitter =
    new LineSplitter(chars => onLine(new String(chars, StandardCharsets.UTF_8).stripSuffix("\n")))

  @tailrec
  def tail(): Unit = {
    val closeAfterRead = isClosed()
    readAvailable()
    if (!closeAfterRead) {
      Thread.sleep(pollInterval.toMillis)
      tail()
    }
  }

  @tailrec
  private def readAvailable(): Unit = {
    val bytes = input.readAvailable()
    if (!bytes.isEmpty) {
      lineSplitter.append(bytes)
      readAvailable()
    }
  }
}
