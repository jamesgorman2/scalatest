package org.scalatest.mill

import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.testresults.state.RunResultStateBuilder
import org.scalatest.mill.eventlog.EventLogFile
import org.scalatest.mill.eventlog.EventLogInput
import org.scalatest.mill.eventlog.EventLogReader
import scala.concurrent.duration.DurationInt

/** The event log file of an in-memory test worker. The worker waits until the lines that it writes are recorded. */
private[mill] final class InMemoryWorkerEventLog(threads: InMemoryBuildThreads) extends EventLogFile {

  private val file: InMemoryEventLogFile = InMemoryEventLogFile()

  private var hasReaderCaughtUp: Boolean = true

  private var isReaderPaused: Boolean = false

  private var hasReaderEnded: Boolean = false

  def name: String = file.name

  def exists: Boolean = file.exists

  def lines: Seq[String] = file.text.linesIterator.toSeq

  /**
   * Writes the lines, then waits until the reader has recorded them and every thread is idle. It does not wait for the
   * reader if the reader is paused or has ended. The reader can end early, such as after a line that it cannot record.
   */
  def write(lines: String*): Unit = {
    threads.locked {
      file.append(lines.map(_ + "\n").mkString)
      hasReaderCaughtUp = false
    }
    awaitReader()
  }

  /**
   * Pauses the reader while `body` runs, then waits as `write` does. This simulates a worker that gets ahead of
   * `scalatest/test`, which reads the log only at intervals.
   */
  def withReaderPaused(body: => Unit): Unit = {
    threads.locked { isReaderPaused = true }
    try {
      body
    } finally {
      threads.locked { isReaderPaused = false }
    }
    awaitReader()
  }

  def newReader(
      addRun: () => RunResultStateBuilder,
      hasExited: () => Boolean,
      addEvent: (RunResultStateBuilder, RunEvent) => Unit = _.add(_)
  ): EventLogReader = {
    // If `addRun` throws, the reader ends without opening the log, so `close` is never called.
    def addRunOrRecordEnd(): RunResultStateBuilder =
      try {
        addRun()
      } catch {
        case thrown: Throwable =>
          recordReaderEnded()
          throw thrown
      }
    new EventLogReader(this, () => addRunOrRecordEnd(), addEvent, hasExited = _ => hasExited(), pollInterval = 1.millis)
  }

  def open(): EventLogInput = new Input(file.open())

  private def awaitReader(): Unit =
    threads.awaitIdle(otherActivity = Option.unless(hasReaderCaughtUp || isReaderPaused || hasReaderEnded)(s"the reader of $name"))

  private def recordReaderEnded(): Unit = threads.locked { hasReaderEnded = true }

  private final class Input(input: EventLogInput) extends EventLogInput {

    // The reader asks for more bytes only after it has recorded every line that it has read.
    def readAvailable(): Array[Byte] =
      threads.locked {
        val bytes = if (isReaderPaused) Array.empty[Byte] else input.readAvailable()
        if (bytes.isEmpty && !isReaderPaused) hasReaderCaughtUp = true
        bytes
      }

    def close(): Unit = {
      recordReaderEnded()
      input.close()
    }
  }
}
