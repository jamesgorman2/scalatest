package org.scalatest.mill.workers

import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.testresults.state.ModuleResultStateBuilder
import org.scalatest.mill.eventlog.EventLogReader
import org.scalatest.mill.output.RunnerOutputCapture

import java.util.concurrent.ExecutionException
import scala.concurrent.{ExecutionContext, Future}
import scala.util.{Failure, Success}
import scala.util.control.NonFatal

/** A test worker that has been launched, with the reader of its event log and the capture of its output. */
private[mill] final class ScalaTestWorker private (
  module: ModuleResultStateBuilder,
  id:     Worker,
  exit:   Future[WorkerExit],
  reader: EventLogReader,
  output: RunnerOutputCapture,
) {

  /** Call `function` when the worker exits. Where it has already exited, call it at once, on the calling thread. */
  def onExit(function: () => Unit): Unit = exit.onComplete(_ => function())(using ExecutionContext.parasitic)

  /**
   * Record how the worker ended, and end its run.
   *
   * @throws java.lang.IllegalStateException if the worker has not exited
   */
  def recordEnd(): Unit = {
    val exited = exit.value.getOrElse(throw new IllegalStateException(s"${id.description} has not exited"))
    // A worker that Mill ran outside its `WorkerTaskCtx` did not start the reader. Its event log can still be read.
    val ranUncaptured = exited.toOption.exists(_.startedProcess) && reader.start()
    reader.close()
    val reading = reader.awaitEnd()
    val outputWithoutRun = output.flushAndStop()

    def addFailure(message: String): Unit =
      reading.run match {
        case Some(run) => run.addFailure(message)
        // Without a run, the output is the only explanation of why the worker died, such as a JVM option it does not accept.
        case None => module.addFailure((message +: outputWithoutRun).mkString("\n"))
      }
    exited match {
      case Success(ended) => recordExit(ended, reading, addFailure)
      case Failure(thrown) => addFailure(s"Could not run ${id.description}: ${ScalaTestWorker.unboxed(thrown)}")
    }
    if (ranUncaptured) {
      addFailure(s"${id.description.capitalize} ran outside scalatest/test's capture, so its output went to Mill's console")
    }
    reading.failure.foreach(thrown => addFailure(s"Could not read the event log of ${id.description}: $thrown"))
    reading.run.foreach(_.end())
  }

  private def recordExit(exit: WorkerExit, reading: EventLogReader.Reading, addFailure: String => Unit): Unit =
    reading.run match {
      case Some(run) if exit.startedProcess => run.workerEnded(wroteResult = exit == WorkerExit.WithResult)
      case None if exit.startedProcess && reading.failure.isEmpty => addFailure(s"${id.description.capitalize} ended before its run started")
      case _ => ()
    }
}

private[mill] object ScalaTestWorker {

  /**
   * Launch a worker. A launch that throws gives a worker that has failed.
   *
   * @param module   the worker's module
   * @param id       the worker's fork group, and its index within that fork group
   * @param reader   the reader of the worker's event log
   * @param output   the capture of the worker's output
   * @param mayStart whether the worker may start. Read just before its process starts.
   * @param launch   launch the worker. It is given a function, which it calls just before the worker's process starts to
   *                 learn whether the worker may start.
   */
  def start(
    module:   ModuleResultStateBuilder,
    id:       Worker,
    reader:   EventLogReader,
    output:   RunnerOutputCapture,
    mayStart: () => Boolean,
  )(launch: (() => Boolean) => Future[WorkerExit]): ScalaTestWorker = {
    // Reading starts with the worker, so a worker that Mill has not yet scheduled does not hold a thread.
    def startReadingWhereAllowed(): Boolean = {
      val starts = mayStart()
      if (starts) reader.start()
      starts
    }
    val exit =
      try {
        launch(() => startReadingWhereAllowed())
      } catch {
        // `NonFatal` does not match a `LinkageError`, which a launch throws where Mill's methods differ from those compiled against.
        case thrown @ (NonFatal(_) | _: LinkageError) => Future.failed(thrown)
      }
    exit.onComplete(_ => reader.workerEnded())(using ExecutionContext.parasitic)
    new ScalaTestWorker(module, id, exit, reader, output)
  }

  // A Scala `Promise` boxes an `InterruptedException` or an `Error` in an `ExecutionException` whose message, "Boxed
  // Exception", hides the cause.
  private def unboxed(thrown: Throwable): Throwable =
    thrown match {
      case boxed: ExecutionException if boxed.getMessage == "Boxed Exception" => Option(boxed.getCause).getOrElse(boxed)
      case other => other
    }
}
