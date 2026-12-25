package org.scalatest.mill.output

import org.scalatest.consolidation.CapturedIO
import org.scalatest.consolidation.testresults.state.AddIO
import org.scalatest.mill.output.lines.LineSplitter

import java.io.{OutputStream, PrintStream}
import java.nio.charset.Charset
import scala.collection.mutable

/** Capture each whole line that a test runner writes, keeping the lines until there is a node to add them to. */
private[mill] final class RunnerOutputCapture(charset: Charset) {

  private val capturedIO = mutable.ArrayBuffer.empty[CapturedIO]
  private var node: Option[AddIO] = None
  private var stopped = false

  private val stdoutLines = new LineSplitter(line => add(CapturedIO.Stdout(new String(line, charset))))
  private val stderrLines = new LineSplitter(line => add(CapturedIO.Stderr(new String(line, charset))))

  val stdout: PrintStream = printStream(stdoutLines)

  val stderr: PrintStream = printStream(stderrLines)

  /** Add the lines captured so far, and every later line, to `node`. */
  def addTo(node: AddIO): Unit =
    synchronized {
      capturedIO.foreach(line => node.add(line))
      capturedIO.clear()
      this.node = Some(node)
    }

  /**
   * Capture the text written since the last line ending, if any, then drop everything written from now on. Call this
   * before the node ends.
   *
   * @return the text of each line that was not added to a node, without its line ending
   */
  def flushAndStop(): Seq[String] =
    synchronized {
      stdoutLines.flush()
      stderrLines.flush()
      stopped = true
      val unattached = capturedIO.map {
        case CapturedIO.Stdout(text) => text.stripLineEnd
        case CapturedIO.Stderr(text) => text.stripLineEnd
      }.toSeq
      capturedIO.clear()
      unattached
    }

  private def append(lines: LineSplitter, bytes: Array[Byte], offset: Int, length: Int): Unit =
    synchronized {
      if (!stopped) lines.append(bytes, offset, length)
    }

  private def add(line: CapturedIO): Unit =
    if (!stopped)
      node match {
        case Some(node) => node.add(line)
        case None => capturedIO += line
      }

  private def printStream(lines: LineSplitter): PrintStream =
    new PrintStream(
      new OutputStream {
        override def write(byte: Int): Unit = append(lines, Array(byte.toByte), 0, 1)

        override def write(bytes: Array[Byte], offset: Int, length: Int): Unit = append(lines, bytes, offset, length)
      },
      true,
      charset,
    )
}

private[mill] object RunnerOutputCapture {

  /** Give the charset of a forked JVM's piped stdout and stderr, which Mill's JVM names in `native.encoding`. */
  def nativeCharset(systemProperty: String => Option[String]): Charset =
    systemProperty("native.encoding").map(Charset.forName).getOrElse(Charset.defaultCharset())
}
