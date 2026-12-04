package org.scalatest.mill

import java.io.OutputStream
import java.util.Arrays
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/**
 * One of the test command's own streams. Passes `capture` each whole line written to it as one write, with its line
 * ending. `end` passes a last line that has no line ending.
 *
 * Lines are split under this stream's lock and passed to `capture` after it is released, so no thread holds this
 * stream's lock while it waits for the capture's lock. Nothing run under the capture's lock writes to this stream.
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
