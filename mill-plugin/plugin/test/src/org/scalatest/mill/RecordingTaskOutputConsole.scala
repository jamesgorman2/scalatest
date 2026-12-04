package org.scalatest.mill

import java.nio.charset.StandardCharsets
import scala.collection.mutable

private[mill] final class RecordingTaskOutputConsole extends TaskOutputConsole {

  private val recorded = mutable.ArrayBuffer.empty[(WriteOrigin, TaskWrite)]

  override def write(origin: WriteOrigin, taskWrite: TaskWrite): Unit =
    synchronized {
      recorded += ((origin, taskWrite))
    }

  def written: Seq[(WriteOrigin, TaskWrite)] =
    synchronized {
      recorded.toSeq
    }

  /** The text of each line of each write, without its line terminator, in the order written. */
  def lines: Seq[String] = written.flatMap((_, taskWrite) => new String(taskWrite.bytes.toArray, StandardCharsets.UTF_8).linesIterator)
}
