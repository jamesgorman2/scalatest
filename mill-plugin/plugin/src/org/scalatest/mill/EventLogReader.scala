package org.scalatest.mill

import java.io.FileNotFoundException
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import org.scalatest.consolidation.EndedRun
import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.RunFeed
import org.scalatest.consolidation.RunProcess
import scala.annotation.tailrec
import scala.concurrent.duration.FiniteDuration
import scala.util.Failure
import scala.util.Success
import scala.util.Try
import scala.util.control.NonFatal

private[mill] final class EventLogReader(
    eventLogFile: EventLogFile,
    addRun: (RunFeed => Unit) => EndedRun,
    addProcessEndedBeforeAnyRun: () => Unit,
    hasExited: RunProcess => Boolean,
    pollInterval: FiniteDuration
) {

  @volatile private var workerEnd: Option[EventLogReader.WorkerEnd] = None
  private val reading: FutureTask[EventLogReader.StreamEnd] = new FutureTask(() => read())
  private val thread: Thread = new Thread(reading, EventLogReader.threadName(eventLogFile))
  thread.setDaemon(true)

  def start(): Unit = thread.start()

  def workerHasEnded(process: WorkerProcess): Unit =
    endWorker(if (process.started) EventLogReader.WorkerEnd.StartedAProcess else EventLogReader.WorkerEnd.StartedNoProcess)

  // Ends the wait for the event log file without showing that the worker started a process that has ended. A reader
  // that then does not find an event log file does not add a process that ended before any run existed in it.
  def workerEndIsUnknown(): Unit = endWorker(EventLogReader.WorkerEnd.Unknown)

  // A failure while reading a run still gives the run, so that the worker's end reaches it. A fatal error is rethrown.
  // A reader that was never started has not added anything.
  def awaitStreamEnd(): EventLogReader.StreamEnd = {
    thread.join()
    if (!reading.isDone)
      EventLogReader.StreamEnd.nothingAdded
    else
      try {
        reading.get()
      } catch {
        case thrown: ExecutionException if NonFatal(thrown.getCause) => EventLogReader.StreamEnd(addedRun = None, failure = Some(thrown.getCause))
        case thrown: ExecutionException => throw thrown.getCause
      }
  }

  private def read(): EventLogReader.StreamEnd =
    awaitEventLogFile() match {
      case EventLogReader.EventLogFileArrival.Appeared => {
        // `addRun` rethrows what its callback throws, and then does not return a run.
        var readFailure = Option.empty[Throwable]
        val run = addRun(feed => readFailure = Try(readRun(feed)).failed.toOption)
        EventLogReader.StreamEnd(addedRun = Some(run), failure = readFailure)
      }
      case EventLogReader.EventLogFileArrival.WillNotAppear => {
        if (workerEnd.contains(EventLogReader.WorkerEnd.StartedAProcess)) {
          addProcessEndedBeforeAnyRun()
        }
        EventLogReader.StreamEnd.nothingAdded
      }
    }

  private def endWorker(end: EventLogReader.WorkerEnd): Unit =
    synchronized {
      if (workerEnd.isEmpty) {
        workerEnd = Some(end)
      }
    }

  @tailrec
  private def awaitEventLogFile(): EventLogReader.EventLogFileArrival = {
    val ended = workerEnd.isDefined
    if (eventLogFile.exists) {
      EventLogReader.EventLogFileArrival.Appeared
    } else if (ended) {
      EventLogReader.EventLogFileArrival.WillNotAppear
    } else {
      Thread.sleep(pollInterval.toMillis)
      awaitEventLogFile()
    }
  }

  private def readRun(feed: RunFeed): Unit = {
    val input = openOnceReadable(failedOpens = 0)
    try {
      new RunReading(feed, input).readUntilProcessExits(process = None)
    } finally {
      input.close()
    }
  }

  @tailrec
  private def openOnceReadable(failedOpens: Int): EventLogInput =
    Try(eventLogFile.open()) match {
      case Success(input) => input
      // On Windows, opening the file just after the emitter moves it into place can fail for a moment with a sharing
      // violation, which Java reports as a `FileNotFoundException`.
      case Failure(_: FileNotFoundException) if failedOpens < EventLogReader.retriedOpens =>
        Thread.sleep(pollInterval.toMillis)
        openOnceReadable(failedOpens + 1)
      case Failure(throwable) => throw throwable
    }

  private final class RunReading(feed: RunFeed, input: EventLogInput) {

    private val lines = new EventLogLines

    @tailrec
    def readUntilProcessExits(process: Option[RunProcess]): Unit = {
      val exitedBeforeRead = process.exists(hasExited)
      val processAfterRead = readToEnd(process)
      if (!exitedBeforeRead) {
        Thread.sleep(pollInterval.toMillis)
        readUntilProcessExits(processAfterRead)
      }
    }

    @tailrec
    private def readToEnd(process: Option[RunProcess]): Option[RunProcess] = {
      val bytes = input.readAvailable()
      if (bytes.isEmpty)
        process
      else
        readToEnd(lines.append(bytes, bytes.length).foldLeft(process)(add))
    }

    private def add(process: Option[RunProcess], line: String): Option[RunProcess] = {
      val event = RunEvent.decode(line)
      feed.add(event)
      process.orElse(event.runProcess)
    }
  }
}

private[mill] object EventLogReader {

  def threadName(eventLogFile: EventLogFile): String = s"scalatest event log reader: ${eventLogFile.name}"

  private val retriedOpens: Int = 500

  final case class StreamEnd(addedRun: Option[EndedRun], failure: Option[Throwable])

  object StreamEnd {
    val nothingAdded: StreamEnd = StreamEnd(addedRun = None, failure = None)
  }

  private enum WorkerEnd {
    case StartedAProcess
    case StartedNoProcess
    case Unknown
  }

  private enum EventLogFileArrival {
    case Appeared
    case WillNotAppear
  }
}
