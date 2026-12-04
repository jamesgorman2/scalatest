package org.scalatest.mill

import java.nio.charset.Charset
import java.util.regex.Pattern
import org.scalatest.consolidation.CapturedLine
import scala.collection.immutable.ArraySeq

/**
 * Turns a write into its captured lines, one for each line, in the order written. Each `\n` ends a line, which keeps
 * the terminator it was written with, `\n` or `\r\n`. Each line is decoded with `charset` and loses every ANSI escape
 * sequence.
 */
private[mill] final class TaskLineText(charset: Charset) {

  def capturedLinesOf(taskWrite: TaskWrite): Seq[CapturedLine] =
    linesOf(taskWrite.bytes).map(lineBytes => TaskLineText.capturedLineOf(textOf(lineBytes), taskWrite.stream))

  // Bytes are split before they are decoded, so a split never cuts a character.
  private def linesOf(bytes: ArraySeq[Byte]): Seq[ArraySeq[Byte]] = {
    val ends = bytes.indices.filter(bytes(_) == '\n').map(_ + 1)
    (0 +: ends).zip(ends :+ bytes.length).collect { case (start, end) if start < end => bytes.slice(start, end) }
  }

  private def textOf(lineBytes: ArraySeq[Byte]): String =
    TaskLineText.escapeSequence.matcher(new String(lineBytes.toArray, charset)).replaceAll("")
}

private object TaskLineText {

  /** A control sequence such as a colour, an operating system command such as a hyperlink, or any other escape sequence. */
  private val escapeSequence: Pattern = Pattern.compile("\u001b(?:\\[[0-?]*[ -/]*[@-~]|\\][^\u0007\u001b]*(?:\u0007|\u001b\\\\)|[ -/]*[0-~])")

  private def capturedLineOf(text: String, stream: LineStream): CapturedLine =
    stream match {
      case LineStream.Stdout => CapturedLine.Stdout(text)
      case LineStream.Stderr => CapturedLine.Stderr(text)
    }
}
