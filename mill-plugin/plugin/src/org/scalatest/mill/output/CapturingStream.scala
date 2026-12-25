package org.scalatest.mill.output

import org.scalatest.consolidation.CapturedIO
import org.scalatest.consolidation.testresults.state.AddIO
import org.scalatest.mill.output.lines.{LineSplitter, PlainTextDecoder}

import java.io.OutputStream

/**
 * Capture each whole line written to this stream into `node`, keeping its line ending.
 *
 * `flush` does not end a line, because Mill flushes a subprocess's output after each read, which can be part of a line.
 */
private[mill] final class CapturingStream(
  asCapturedIO: String => CapturedIO,
  decoder: PlainTextDecoder,
  node: AddIO,
  period: CapturePeriod,
) extends OutputStream {

  private val splitter = new LineSplitter(line => node.add(asCapturedIO(decoder.decode(line))))

  override def write(byte: Int): Unit = write(Array(byte.toByte), 0, 1)

  override def write(bytes: Array[Byte], offset: Int, length: Int): Unit =
    period.capture(splitter.append(bytes, offset, length))

  /** Capture the text written since the last line ending, if any. Call it only as the period ends. */
  def flushLastLine(): Unit = splitter.flush()
}
