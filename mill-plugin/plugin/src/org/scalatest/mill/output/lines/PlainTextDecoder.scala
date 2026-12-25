package org.scalatest.mill.output.lines

import java.nio.charset.Charset
import java.util.regex.Pattern

/** Decode a line, removing its ANSI escape sequences. */
final class PlainTextDecoder(charset: Charset) {

  def decode(line: Array[Byte]): String = PlainTextDecoder.escapeSequence.matcher(new String(line, charset)).replaceAll("")
}

private[mill] object PlainTextDecoder {

  /** A control sequence such as a colour, an operating system command such as a hyperlink, or any other escape sequence. */
  private val escapeSequence: Pattern = Pattern.compile("\u001b(?:\\[[0-?]*[ -/]*[@-~]|\\][^\u0007\u001b]*(?:\u0007|\u001b\\\\)|[ -/]*[0-~])")
}
