package org.scalatest.mill.workers

import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.testresults.state.{ModuleResultStateBuilder, RunResultStateBuilder}
import org.scalatest.events.TestClassName
import org.scalatest.mill.eventlog.EventLogReader
import org.scalatest.mill.output.RunnerOutputCapture

import java.util.concurrent.ExecutionException
import scala.concurrent.{ExecutionContext, Future}
import scala.util.{Failure, Success, Try}
import scala.util.control.NonFatal

/** A test worker that has been launched, with the reader of its event log and the capture of its output. */
private[mill] final class ScalaTestWorker private (
  module:              ModuleResultStateBuilder,
  id:                  Worker,
  exit:                Future[WorkerExit],
  reader:              EventLogReader,
  output:              RunnerOutputCapture,
  assignedTestClasses: () => Set[TestClassName],
) {

  /** If the worker has already exited, calls `callback` immediately on the calling thread. */
  def onExit(callback: () => Unit): Unit = exit.onComplete(_ => callback())(using ExecutionContext.parasitic)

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
    addAssignedTestClasses(exited, reading.run)
    reading.run.foreach(_.end())
  }

  private def addAssignedTestClasses(exited: Try[WorkerExit], startedRun: Option[RunResultStateBuilder]): Unit = {
    def addTo(addAssigned: Set[TestClassName] => Unit): Unit =
      Try(assignedTestClasses()) match {
        case Success(assigned) => addAssigned(assigned)
        case Failure(thrown) => module.addUnreadableAssignment(s"Could not read the claim files of ${id.description}: $thrown")
      }
    startedRun match {
      case Some(run) => addTo(run.addAssigned)
      case None if exited != Success(WorkerExit.NotStarted) => addTo(module.addAssignedWithoutRun)
      case None => ()
    }
  }

  private def recordExit(exit: WorkerExit, reading: EventLogReader.Reading, addFailure: String => Unit): Unit =
    reading.run match {
      case Some(run) if exit.startedProcess => run.workerEnded(Option.when(exit == WorkerExit.WithResult)(Vector.empty))
      case None if exit.startedProcess && reading.failure.isEmpty => addFailure(s"${id.description.capitalize} ended before its run started")
      case _ => ()
    }
}

private[mill] object ScalaTestWorker {

  /**
   * Launches a worker. If the launch throws, returns a worker that has failed.
   *
   * @param assignedTestClasses returns the test classes assigned to the worker. It is called only after the worker has
   *                            ended, and can throw if they cannot be read.
   * @param canStart            called just before the worker's process starts
   * @param launch              launches the worker. It must call the function that it receives just before the worker's
   *                            process starts. If that function returns false, it must not start the process.
   */
  def start(
    module:              ModuleResultStateBuilder,
    id:                  Worker,
    reader:              EventLogReader,
    output:              RunnerOutputCapture,
    assignedTestClasses: () => Set[TestClassName],
    canStart:            () => Boolean,
  )(launch: (() => Boolean) => Future[WorkerExit]): ScalaTestWorker = {
    // Reading starts with the worker, so a worker that Mill has not yet scheduled does not hold a thread.
    def startReaderIfAllowed(): Boolean = {
      val isAllowed = canStart()
      if (isAllowed) reader.start()
      isAllowed
    }
    val exit =
      try {
        launch(() => startReaderIfAllowed())
      } catch {
        // `NonFatal` does not match a `LinkageError`, which a launch throws where Mill's methods differ from those compiled against.
        case thrown @ (NonFatal(_) | _: LinkageError) => Future.failed(thrown)
      }
    exit.onComplete(_ => reader.workerEnded())(using ExecutionContext.parasitic)
    new ScalaTestWorker(module, id, exit, reader, output, assignedTestClasses)
  }

  // A Scala `Promise` boxes an `InterruptedException` or an `Error` in an `ExecutionException` whose message, "Boxed
  // Exception", hides the cause.
  private def unboxed(thrown: Throwable): Throwable =
    thrown match {
      case boxed: ExecutionException if boxed.getMessage == "Boxed Exception" => Option(boxed.getCause).getOrElse(boxed)
      case other => other
    }
}
