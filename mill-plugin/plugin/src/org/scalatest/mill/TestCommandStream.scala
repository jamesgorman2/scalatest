package org.scalatest.mill

import java.io.OutputStream
import java.util.Arrays
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/**
 * One of the streams of an evaluation of `scalatest/test` itself. Passes `capture` each whole line written to it as
 * one write, with its line ending. `TestCommandStream.withPartialLinesPassed` passes the bytes written since the last
 * line ending, and bytes written after it start a new line. `end` passes a last line that does not have a line
 * ending. After `end`, each write is passed on at once as one write, so a pool thread or subprocess that writes
 * after the evaluation's body has ended does not lose any bytes.
 *
 * This stream holds its lock from taking a write's bytes until `capture` has taken every line cut from them, so a line
 * cut before `withPartialLinesPassed` takes the lock reaches the capture before its action runs. This stream's lock
 * therefore comes before the capture's lock. Code run under the capture's lock does not write to this stream.
 */
private[mill] final class TestCommandStream(stream: LineStream, lineText: TaskLineText, capture: TaskOutputCapture) extends OutputStream {

  private val splitter = new LineSplitter

  private var ended = false

  override def write(byte: Int): Unit = write(Array(byte.toByte), 0, 1)

  override def write(bytes: Array[Byte], offset: Int, length: Int): Unit =
    synchronized {
      pass(writesOf(Arrays.copyOfRange(bytes, offset, offset + length)))
    }

  private def withPartialLinePassed[A](action: => A): A =
    synchronized {
      pass(splitter.takeRest().toSeq)
      action
    }

  def end(): Unit =
    synchronized {
      ended = true
      pass(splitter.takeRest().toSeq)
    }

  private def writesOf(bytes: Array[Byte]): Seq[Array[Byte]] =
    if (ended) {
      Seq(bytes).filter(_.nonEmpty)
    } else {
      val lines = mutable.ArrayBuffer.empty[Array[Byte]]
      splitter.append(bytes, bytes.length)(lineBytes => lines += lineBytes :+ '\n'.toByte)
      lines.toSeq
    }

  private def pass(writes: Seq[Array[Byte]]): Unit =
    writes.foreach { writeBytes =>
      val taskWrite = TaskWrite(ArraySeq.unsafeWrapArray(writeBytes), stream)
      capture.testCommandWrote(lineText.capturedLinesOf(taskWrite), taskWrite)
    }
}

private[mill] object TestCommandStream {

  /**
   * Takes `stdout`'s lock, then `stderr`'s, passes on both streams' partial lines, runs `action` and releases both
   * locks. Other writes of either stream do not reach the capture while `action` runs. Only this method takes both
   * streams' locks, always in this order.
   */
  def withPartialLinesPassed[A](stdout: TestCommandStream, stderr: TestCommandStream)(action: => A): A =
    stdout.withPartialLinePassed(stderr.withPartialLinePassed(action))
}
