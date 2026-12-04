package org.scalatest.mill

import java.nio.charset.StandardCharsets
import scala.collection.mutable

private[mill] final class RecordingTaskOutputConsole extends TaskOutputConsole {

  private val recorded = mutable.ArrayBuffer.empty[(LineOrigin, WrittenLine)]

  override def write(origin: LineOrigin, line: WrittenLine): Unit =
    synchronized {
      recorded += ((origin, line))
    }

  /** Each line written, with its origin, in the order written. */
  def written: Seq[(LineOrigin, WrittenLine)] =
    synchronized {
      recorded.toSeq
    }

  /** The text of each line written, without its line terminator, in the order written. */
  def lines: Seq[String] = written.map((_, line) => new String(line.bytes.toArray, StandardCharsets.UTF_8).stripLineEnd)
}
