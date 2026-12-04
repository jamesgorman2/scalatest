package org.scalatest.mill

import java.io.OutputStream
import java.util.Arrays
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/**
 * One of the test command's own streams. Passes each whole line written to it to `capture` as one write, keeping its
 * line ending, and passes a last line with no line ending at `end`.
 *
 * Lines are split under this stream's lock and passed to `capture` after it is released. A thread that holds the
 * capture's lock can then write to this stream while another thread's line is being passed.
 */
private[mill] final class TestCommandStream(stream: LineStream, lineText: TaskLineText, capture: TaskOutputCapture) extends OutputStream {

  private val splitter = new LineSplitter

  override def write(byte: Int): Unit = write(Array(byte.toByte), 0, 1)

  override def write(bytes: Array[Byte], offset: Int, length: Int): Unit = pass(linesEndedBy(Arrays.copyOfRange(bytes, offset, offset + length)))

  def end(): Unit = pass(synchronized(splitter.takeRest().toSeq))

  private def linesEndedBy(bytes: Array[Byte]): Seq[Array[Byte]] =
    synchronized {
      val lines = mutable.ArrayBuffer.empty[Array[Byte]]
      splitter.append(bytes, bytes.length)(lineBytes => lines += lineBytes :+ '\n'.toByte)
      lines.toSeq
    }

  private def pass(lines: Seq[Array[Byte]]): Unit =
    lines.foreach { lineBytes =>
      val taskWrite = TaskWrite(ArraySeq.unsafeWrapArray(lineBytes), stream)
      capture.testCommandWrote(lineText.capturedLinesOf(taskWrite), taskWrite)
    }
}
