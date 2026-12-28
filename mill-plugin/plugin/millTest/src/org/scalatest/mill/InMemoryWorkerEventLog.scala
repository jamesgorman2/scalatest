package org.scalatest.mill

import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.testresults.state.RunResultStateBuilder
import org.scalatest.mill.eventlog.EventLogFile
import org.scalatest.mill.eventlog.EventLogInput
import org.scalatest.mill.eventlog.EventLogReader
import scala.concurrent.duration.DurationInt

/** The event log file of an in-memory test worker, whose writer waits until the lines that it wrote are recorded. */
private[mill] final class SteppedEventLog(threads: SteppedThreads) extends EventLogFile {

  private val file: InMemoryEventLogFile = InMemoryEventLogFile()

  private var isRead: Boolean = true

  private var isHeldBack: Boolean = false

  private var hasReaderEnded: Boolean = false

  def name: String = file.name

  def exists: Boolean = file.exists

  def lines: Seq[String] = file.text.linesIterator.toSeq

  /**
   * Write the lines, then wait until every thread is at rest and, unless the lines are held back, the log's reader has
   * recorded them. Where the reader has ended, such as after a line that it could not record, the lines are never read,
   * and the worker runs on.
   */
  def write(lines: String*): Unit = {
    threads.locked {
      file.append(lines.map(_ + "\n").mkString)
      isRead = false
    }
    awaitReader()
  }

  /**
   * Hold back every line that `writeAhead` writes until it returns, then wait as `write` does. A worker can get this far
   * ahead of `scalatest/test`, which reads the log only at intervals.
   */
  def heldBackDuring(writeAhead: => Unit): Unit = {
    threads.locked { isHeldBack = true }
    try {
      writeAhead
    } finally {
      threads.locked { isHeldBack = false }
    }
    awaitReader()
  }

  /**
   * Make the log's reader. The log learns that the reader has ended when its input is closed or, where `addRun` throws
   * before the log is opened, from here.
   */
  def reader(
      addRun: () => RunResultStateBuilder,
      hasExited: () => Boolean,
      addEvent: (RunResultStateBuilder, RunEvent) => Unit = _.add(_)
  ): EventLogReader = {
    def addRunOrEnd(): RunResultStateBuilder =
      try {
        addRun()
      } catch {
        case thrown: Throwable =>
          readerEnded()
          throw thrown
      }
    new EventLogReader(this, () => addRunOrEnd(), addEvent, hasExited = _ => hasExited(), pollInterval = 1.millis)
  }

  def open(): EventLogInput = new Input(file.open())

  private def awaitReader(): Unit = threads.awaitRest(alsoAwaited = Option.unless(isRead || isHeldBack || hasReaderEnded)(s"the reader of $name"))

  private def readerEnded(): Unit = threads.locked { hasReaderEnded = true }

  private final class Input(input: EventLogInput) extends EventLogInput {

    // The reader asks for more only once it has recorded each line that it has read.
    def readAvailable(): Array[Byte] =
      threads.locked {
        val bytes = if (isHeldBack) Array.empty[Byte] else input.readAvailable()
        if (bytes.isEmpty && !isHeldBack) isRead = true
        bytes
      }

    def close(): Unit = {
      readerEnded()
      input.close()
    }
  }
}
