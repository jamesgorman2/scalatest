package org.scalatest.mill

import java.util.concurrent.ExecutionException
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.EndedRun
import org.scalatest.consolidation.ModuleName
import scala.concurrent.ExecutionContext
import scala.concurrent.Future
import scala.util.Failure
import scala.util.Success
import scala.util.Try

private[mill] final class WorkerRun(
    consolidation: Consolidation,
    module: ModuleName,
    workerName: String,
    reader: EventLogReader,
    capture: OutputCapture
) {

  private var started: Try[Future[WorkerProcess]] = Failure(new IllegalStateException(s"$workerName was never started"))
  private var readerState: WorkerRun.ReaderState = WorkerRun.ReaderState.NotStarted

  def start(startWorker: (() => Unit) => Future[WorkerProcess]): Unit = {
    // The reader starts when the worker starts, so a worker Mill has not yet scheduled holds no reader thread.
    started = WorkerRun.abandoningOnThrow(abandon())(Try(startWorker(() => startReading())))
    started match {
      case Success(workerEnd) => workerEnd.onComplete(tellReaderOfEnd)(using ExecutionContext.parasitic)
      // A start that throws does not show that a process started.
      case Failure(_) => reader.workerEndIsUnknown()
    }
  }

  def end(awaitWorker: Future[WorkerProcess] => Unit): WorkerRun.Ending = {
    val ended = WorkerRun.abandoningOnThrow(abandon()) {
      started.flatMap(workerEnd => Try(awaitWorker(workerEnd)).flatMap(_ => endOf(workerEnd)))
    }
    // Only a worker that ended normally has stopped Mill's threads pumping its output. A failed one, as when Mill
    // cancels the task, can leave its process and those threads running, so the capture's streams stay open.
    ended.foreach(_ => capture.endStreams())
    tellReaderOfEnd(ended)
    val startedUncaptured = ended.toOption.exists(_.started) && startReadingLate()
    val streamEnd = if (closeReader()) reader.awaitStreamEnd() else EventLogReader.StreamEnd.nothingAdded
    // Where Mill's future failed, whether the worker wrote its result is unknown, so its run keeps the outcome its
    // event stream gives.
    for {
      process <- ended.toOption
      run <- streamEnd.addedRun
    } {
      WorkerRun.tellHowWorkerEnded(run, process)
    }
    ended.failed.foreach(throwable => consolidation.addModuleFailure(module, s"Starting $workerName failed: ${WorkerRun.unboxed(throwable)}"))
    if (startedUncaptured) {
      consolidation.addModuleFailure(module, s"Capturing the output of $workerName failed: the worker ran outside the test command's capture, so its output went to Mill's console")
    }
    streamEnd.failure.foreach(throwable => consolidation.addModuleFailure(module, s"Reading the event log of $workerName failed: $throwable"))
    WorkerRun.Ending.of(ended)
  }

  def abandon(): Unit = {
    closeReader()
    // The worker's start threw, or the test command stops waiting for the worker. A reader not yet told of the worker's
    // end adds no process that ended before any run existed in it; one already told keeps that end.
    reader.workerEndIsUnknown()
    stopCapturing()
  }

  private def tellReaderOfEnd(ended: Try[WorkerProcess]): Unit =
    ended match {
      case Success(process) => reader.workerHasEnded(process)
      // A failed end does not show that a process started. An end fails where the start threw, Mill's future failed,
      // waiting for the future threw, or the future was not complete once awaited.
      case Failure(_) => reader.workerEndIsUnknown()
    }

  private def startReading(): Unit =
    synchronized {
      if (readerState == WorkerRun.ReaderState.NotStarted) {
        reader.start()
        readerState = WorkerRun.ReaderState.Started
      }
    }

  private def startReadingLate(): Boolean =
    synchronized {
      val late = readerState == WorkerRun.ReaderState.NotStarted
      // The event log file outlives the worker's process, so a reader started after the worker has ended still reads
      // the whole run.
      startReading()
      late
    }

  private def closeReader(): Boolean =
    synchronized {
      // Once the reader is closed, a worker starting late, as when Mill runs an async body after the task is cancelled,
      // starts no reader.
      readerState = readerState.afterClosing
      readerState == WorkerRun.ReaderState.ClosedAfterStarting
    }

  private def stopCapturing(): Unit = capture.stopCapturing()

  private def endOf(workerEnd: Future[WorkerProcess]): Try[WorkerProcess] =
    workerEnd.value.getOrElse(Failure(new IllegalStateException(s"$workerName had not ended once awaited")))
}

private[mill] object WorkerRun {

  enum Ending {
    case EndedWithResult
    case EndedWithoutResult
    case StartedNoProcess
    case Failed
  }

  object Ending {
    def of(ended: Try[WorkerProcess]): Ending =
      ended match {
        case Failure(_) => Failed
        case Success(WorkerProcess.EndedWithResult) => EndedWithResult
        case Success(WorkerProcess.EndedWithoutResult) => EndedWithoutResult
        case Success(WorkerProcess.NotStarted) => StartedNoProcess
      }
  }

  private enum ReaderState {
    case NotStarted
    case Started
    case ClosedBeforeStarting
    case ClosedAfterStarting

    def afterClosing: ReaderState =
      this match {
        case NotStarted | ClosedBeforeStarting => ClosedBeforeStarting
        case Started | ClosedAfterStarting => ClosedAfterStarting
      }
  }

  def startEach[A](workers: Seq[A])(start: A => WorkerRun): Seq[WorkerRun] =
    workers.foldLeft(Vector.empty[WorkerRun]) { (started, worker) =>
      started :+ abandoningOnThrow(started.foreach(_.abandon()))(start(worker))
    }

  def endEach(workerRuns: Seq[WorkerRun])(awaitWorker: Future[WorkerProcess] => Unit): Seq[Ending] =
    try {
      workerRuns.tails.toSeq.collect { case workerRun +: notYetEnded =>
        abandoningOnThrow(notYetEnded.foreach(_.abandon()))(workerRun.end(awaitWorker))
      }
    } finally {
      // A failed worker can go on writing output, which must not reach a run that has ended.
      workerRuns.foreach(_.stopCapturing())
    }

  private def tellHowWorkerEnded(run: EndedRun, process: WorkerProcess): Unit =
    process match {
      case WorkerProcess.EndedWithResult => run.workerEnded(wroteResult = true)
      case WorkerProcess.EndedWithoutResult => run.workerEnded(wroteResult = false)
      // A worker that started no process wrote no result and has no run to tell.
      case WorkerProcess.NotStarted => ()
    }

  private def unboxed(throwable: Throwable): Throwable =
    throwable match {
      // A Scala `Promise` boxes an `InterruptedException` or an `Error` in an `ExecutionException` whose message,
      // "Boxed Exception", hides the cause.
      case boxed: ExecutionException if boxed.getMessage == "Boxed Exception" => Option(boxed.getCause).getOrElse(boxed)
      case other => other
    }

  private def abandoningOnThrow[A](abandon: => Unit)(body: => A): A =
    try {
      body
    } catch {
      case throwable: Throwable =>
        abandon
        throw throwable
    }
}
