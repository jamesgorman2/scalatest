package org.scalatest.mill

import java.io.OutputStream
import java.io.PrintStream
import java.nio.charset.Charset
import java.util.Locale

/**
 * A `PrintStream` that holds no lock of its own while it writes to `target`. Each `print` or `println` reaches `target`
 * as one write, with `println`'s line separator.
 *
 * `PrintStream` holds its lock while it writes to the stream under it, so a thread that holds `TaskOutputCapture`'s
 * lock and prints to a `TestCommandStream` would take the two locks in the opposite order to a thread whose line is
 * being passed to the capture.
 */
private[mill] final class UnlockedPrintStream(target: OutputStream, charset: Charset) extends PrintStream(target, false, charset) {

  override def write(byte: Int): Unit = target.write(byte)

  override def write(bytes: Array[Byte], offset: Int, length: Int): Unit = target.write(bytes, offset, length)

  override def write(bytes: Array[Byte]): Unit = target.write(bytes)

  override def writeBytes(bytes: Array[Byte]): Unit = target.write(bytes)

  override def flush(): Unit = target.flush()

  override def close(): Unit = target.close()

  override def print(value: Boolean): Unit = printText(String.valueOf(value))

  override def print(value: Char): Unit = printText(String.valueOf(value))

  override def print(value: Int): Unit = printText(String.valueOf(value))

  override def print(value: Long): Unit = printText(String.valueOf(value))

  override def print(value: Float): Unit = printText(String.valueOf(value))

  override def print(value: Double): Unit = printText(String.valueOf(value))

  override def print(value: Array[Char]): Unit = printText(new String(value))

  override def print(value: String): Unit = printText(String.valueOf(value))

  override def print(value: Object): Unit = printText(String.valueOf(value))

  override def println(): Unit = printLine("")

  override def println(value: Boolean): Unit = printLine(String.valueOf(value))

  override def println(value: Char): Unit = printLine(String.valueOf(value))

  override def println(value: Int): Unit = printLine(String.valueOf(value))

  override def println(value: Long): Unit = printLine(String.valueOf(value))

  override def println(value: Float): Unit = printLine(String.valueOf(value))

  override def println(value: Double): Unit = printLine(String.valueOf(value))

  override def println(value: Array[Char]): Unit = printLine(new String(value))

  override def println(value: String): Unit = printLine(String.valueOf(value))

  override def println(value: Object): Unit = printLine(String.valueOf(value))

  override def format(format: String, args: Object*): PrintStream = {
    printText(String.format(format, args*))
    this
  }

  override def format(locale: Locale, format: String, args: Object*): PrintStream = {
    printText(String.format(locale, format, args*))
    this
  }

  private def printLine(text: String): Unit = printText(text + System.lineSeparator())

  private def printText(text: String): Unit = target.write(text.getBytes(charset))
}
