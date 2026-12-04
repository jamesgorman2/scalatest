package org.scalatest.mill

import java.io.OutputStream
import java.util.Arrays
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/**
 * One of the test command's own streams. Passes `capture` each whole line written to it as one write, with its line
 * ending. `passPartialLine` passes the bytes written since the last line ending, and bytes written after it start a new
 * line. `end` passes a last line that has no line ending. After `end`, each write is passed on at once as one write,
 * so a pool thread or subprocess that writes after the test command's body has ended loses no bytes.
 *
 * Lines are split under this stream's lock and passed to `capture` after it is released, so no thread holds this
 * stream's lock while it waits for the capture's lock. Nothing run under the capture's lock writes to this stream.
 */
private[mill] final class TestCommandStream(stream: LineStream, lineText: TaskLineText, capture: TaskOutputCapture) extends OutputStream {

  private val splitter = new LineSplitter

  private var ended = false

  override def write(byte: Int): Unit = write(Array(byte.toByte), 0, 1)

  override def write(bytes: Array[Byte], offset: Int, length: Int): Unit = pass(writesOf(Arrays.copyOfRange(bytes, offset, offset + length)))

  def passPartialLine(): Unit = pass(synchronized(splitter.takeRest().toSeq))

  def end(): Unit =
    pass(synchronized {
      ended = true
      splitter.takeRest().toSeq
    })

  private def writesOf(bytes: Array[Byte]): Seq[Array[Byte]] =
    synchronized {
      if (ended) {
        Seq(bytes).filter(_.nonEmpty)
      } else {
        val lines = mutable.ArrayBuffer.empty[Array[Byte]]
        splitter.append(bytes, bytes.length)(lineBytes => lines += lineBytes :+ '\n'.toByte)
        lines.toSeq
      }
    }

  private def pass(writes: Seq[Array[Byte]]): Unit =
    writes.foreach { writeBytes =>
      val taskWrite = TaskWrite(ArraySeq.unsafeWrapArray(writeBytes), stream)
      capture.testCommandWrote(lineText.capturedLinesOf(taskWrite), taskWrite)
    }
}
