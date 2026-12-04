package org.scalatest.mill

import java.nio.charset.Charset
import java.util.regex.Pattern
import org.scalatest.consolidation.CapturedLine
import scala.collection.immutable.ArraySeq

/**
 * Splits a write into captured lines, in the order written. Each `\n` ends a line, and a line keeps its line ending, `\n`
 * or `\r\n`. Each line is decoded with `charset`, and its ANSI escape sequences are removed.
 */
private[mill] final class TaskLineText(val charset: Charset) {

  def capturedLinesOf(taskWrite: TaskWrite): Seq[CapturedLine] =
    linesOf(taskWrite.bytes).map(lineBytes => taskWrite.stream.capturedLineOf(textOf(lineBytes)))

  // Bytes are split before they are decoded, so a split never cuts a character.
  private def linesOf(bytes: ArraySeq[Byte]): Seq[ArraySeq[Byte]] = {
    def endOfLineStartingAt(start: Int): Int = {
      val lineEnding = bytes.indexOf('\n'.toByte, start)
      if (lineEnding < 0) bytes.length else lineEnding + 1
    }
    val lineStarts = Iterator.iterate(0)(endOfLineStartingAt).takeWhile(_ < bytes.length)
    lineStarts.map(start => bytes.slice(start, endOfLineStartingAt(start))).toVector
  }

  private def textOf(lineBytes: ArraySeq[Byte]): String =
    TaskLineText.escapeSequence.matcher(new String(lineBytes.toArray, charset)).replaceAll("")
}

extension (line: CapturedLine) {

  private[mill] def textWithoutLineEnding: String = {
    val text = line match {
      case CapturedLine.Stdout(text) => text
      case CapturedLine.Stderr(text) => text
    }
    if (text.endsWith("\r\n"))
      text.dropRight(2)
    else
      text.stripSuffix("\n")
  }
}

private[mill] object TaskLineText {

  /** A control sequence such as a colour, an operating system command such as a hyperlink, or any other escape sequence. */
  private val escapeSequence: Pattern = Pattern.compile("\u001b(?:\\[[0-?]*[ -/]*[@-~]|\\][^\u0007\u001b]*(?:\u0007|\u001b\\\\)|[ -/]*[0-~])")
}
