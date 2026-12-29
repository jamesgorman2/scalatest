package org.scalatest.mill.eventlog

import org.scalatest.consolidation.{RunEvent, RunProcess}
import org.scalatest.consolidation.testresults.state.RunResultStateBuilder

import java.io.FileNotFoundException
import java.util.concurrent.{ExecutionException, FutureTask}
import scala.annotation.tailrec
import scala.concurrent.duration.{DurationInt, FiniteDuration}
import scala.util.{Failure, Success, Try}

/**
 * Read a test worker's event log into its run, on a thread of its own.
 *
 * @param eventLogFile the file the worker writes its events to
 * @param addRun       adds the worker's run to its module. Called once the event log file exists.
 * @param addEvent     adds the next event to the run
 * @param hasExited    returns true if the process that writes the run's events has exited
 * @param pollInterval the pause between attempts to find, open and read the event log file
 */
private[mill] final class EventLogReader(
  eventLogFile: EventLogFile,
  addRun:       () => RunResultStateBuilder,
  addEvent:     (RunResultStateBuilder, RunEvent) => Unit,
  hasExited:    RunProcess => Boolean,
  pollInterval: FiniteDuration,
) {

  import EventLogReader.*

  private var state: State = State.NotStarted
  @volatile private var workerHasEnded = false

  private val reading: FutureTask[Reading] = new FutureTask(() => read())
  private val thread: Thread = new Thread(reading, threadName(eventLogFile))
  thread.setDaemon(true)

  /**
   * Start reading, unless this reader has already started or closed.
   *
   * @return whether this call started it
   */
  def start(): Boolean =
    synchronized {
      val starts = state == State.NotStarted
      if (starts) {
        thread.start()
        state = State.Started
      }
      starts
    }

  /** Stop waiting for the event log file to appear. A file that exists is still read to its end. */
  def workerEnded(): Unit = workerHasEnded = true

  /** Stop a later `start` from starting this reader. */
  def close(): Unit = synchronized { state = State.Closed }

  /** Wait for reading to end. A reader that never started has not read anything. */
  def awaitEnd(): Reading = {
    thread.join()
    if (!reading.isDone)
      Reading.nothing
    else
      try {
        reading.get()
      } catch {
        case thrown: ExecutionException => Reading(run = None, failure = Some(thrown.getCause))
      }
  }

  private def read(): Reading =
    if (awaitEventLogFile()) {
      val run = addRun()
      Reading(run = Some(run), failure = Try(readInto(run)).failed.toOption)
    } else {
      Reading.nothing
    }

  @tailrec
  private def awaitEventLogFile(): Boolean = {
    // Read before looking for the file, which the worker may write just before it ends.
    val ended = workerHasEnded
    if (eventLogFile.exists)
      true
    else if (ended)
      false
    else {
      Thread.sleep(pollInterval.toMillis)
      awaitEventLogFile()
    }
  }

  private def readInto(run: RunResultStateBuilder): Unit = {
    val input = open(failedAttempts = 0)
    try {
      var process = Option.empty[RunProcess]
      new LogTailer(
        input = input,
        onLine = line => {
          val event = RunEvent.decode(line)
          addEvent(run, event)
          process = process.orElse(event.process)
        },
        isClosed = () => process.exists(hasExited),
        pollInterval = pollInterval,
      ).tail()
    } finally {
      input.close()
    }
  }

  @tailrec
  private def open(failedAttempts: Int): EventLogInput =
    Try(eventLogFile.open()) match {
      case Success(input) =>
        input
      // On Windows, opening a file just after it is moved into place can fail for a moment with a sharing violation,
      // which Java reports as a `FileNotFoundException`.
      case Failure(_: FileNotFoundException) if failedAttempts < maxFailedAttempts =>
        Thread.sleep(pollInterval.toMillis)
        open(failedAttempts + 1)
      case Failure(thrown) =>
        throw thrown
    }
}

private[mill] object EventLogReader {

  private val maxFailedAttempts: Int = 500

  def from(eventLogFile: os.Path, addRun: () => RunResultStateBuilder, addEvent: (RunResultStateBuilder, RunEvent) => Unit): EventLogReader =
    new EventLogReader(
      eventLogFile = EventLogFile(eventLogFile),
      addRun = addRun,
      addEvent = addEvent,
      hasExited = ProcessExit.hasExited(ProcessExit.processHandleLookup),
      pollInterval = 10.millis,
    )

  def threadName(eventLogFile: EventLogFile): String = s"scalatest event log reader: ${eventLogFile.name}"

  /**
   * @param run     the run that was added, or `None` where the event log file never existed or a fatal error stopped the
   *                reading
   * @param failure what adding or reading the run threw
   */
  final case class Reading(run: Option[RunResultStateBuilder], failure: Option[Throwable])

  object Reading {
    val nothing: Reading = Reading(run = None, failure = None)
  }

  private enum State {
    case NotStarted
    case Started
    case Closed
  }
}
