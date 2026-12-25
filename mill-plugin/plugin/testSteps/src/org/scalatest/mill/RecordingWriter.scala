package org.scalatest.mill

import org.scalatest.consolidation.Writer
import scala.collection.mutable

private[mill] final class RecordingWriter extends Writer {

  private val printedText = new StringBuilder

  private val printedLines = mutable.ArrayBuffer.empty[String]

  /** Everything printed. Each whole line ends with the system's line separator. */
  def text: String = printedText.toString

  /** The text printed as whole lines, without line endings. */
  def lines: Seq[String] = printedLines.toSeq

  override def print(flush: Boolean)(text: String): Unit = printedText.append(text)

  override def println(line: String): Unit = {
    printedText.append(line).append(System.lineSeparator())
    printedLines += line
  }

  override def flush(): Unit = ()
}
