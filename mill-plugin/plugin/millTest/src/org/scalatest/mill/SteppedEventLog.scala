package org.scalatest.mill

import org.scalatest.mill.eventlog.EventLogFile
import org.scalatest.mill.eventlog.EventLogInput

/** The event log file of an in-memory test worker, whose writer can wait until the lines that it wrote are recorded. */
private[mill] final class SteppedEventLog(threads: SteppedThreads) extends EventLogFile {

  private val file: InMemoryEventLogFile = InMemoryEventLogFile()

  private var isRead: Boolean = true

  def name: String = file.name

  def exists: Boolean = file.exists

  /** Write the lines, then wait until the log's reader has recorded them and every thread is at rest. */
  def write(lines: String*): Unit = {
    threads.change {
      file.append(lines.map(_ + "\n").mkString)
      isRead = false
    }
    threads.awaitRest(isRead)
  }

  def open(): EventLogInput = new Input(file.open())

  private final class Input(input: EventLogInput) extends EventLogInput {

    // The reader asks for more only once it has recorded each line that it has read.
    def readAvailable(): Array[Byte] =
      threads.change {
        val bytes = input.readAvailable()
        if (bytes.isEmpty) isRead = true
        bytes
      }

    def close(): Unit = {
      threads.change { isRead = true }
      input.close()
    }
  }
}
