package org.scalatest.consolidation.testresults.state

import java.time.Instant
import org.scalatest.consolidation.{ CapturedIO, RunEvent, Worker }
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.events.{ RunOutcome, TestClassName, TestEvent, TestEventLogEvent }

/** Records one run of a module. */
trait RunResultStateBuilder extends AddIO {

  /**
   * Adds the run's next event, in the order in which the run wrote its events.
   *
   * @throws java.lang.IllegalStateException if the run, its module or the consolidation has ended
   */
  def add(event: RunEvent): Unit

  /**
   * Adds the next line captured from the run's processes.
   *
   * @throws java.lang.IllegalStateException if the run, its module or the consolidation has ended
   */
  def add(line: CapturedIO): Unit

  /**
   * Attaches the message of a failure that belongs to the run, such as its event log not being readable.
   *
   * @throws java.lang.IllegalStateException if the run, its module or the consolidation has ended
   */
  def addFailure(message: String): Unit

  /**
   * Ends the run.
   *
   * @throws java.lang.IllegalStateException if the run, its module or the consolidation has ended
   */
  def end(): Unit

  /**
   * Records whether the run's test worker wrote its result.
   *
   * @throws java.lang.IllegalStateException if the run, its module or the consolidation has ended, or if it was already
   *                                         called with the other value
   */
  def workerEnded(wroteResult: Boolean): Unit

  /**
   * Adds test classes assigned to the run.
   *
   * @throws java.lang.IllegalStateException if the run, its module or the consolidation has ended
   */
  private[scalatest] def addAssigned(classes: Iterable[TestClassName]): Unit
}

object RunResultStateBuilder {

  /** @param writeToModule makes a change under the consolidation's lock, or throws if the module or the consolidation has ended */
  final class Impl private[state] (private[state] val worker: Option[Worker], writeToModule: (=> Unit) => Unit) extends RunResultStateBuilder {

    private var number = RunNumber(1)
    private var failures = Vector.empty[String]
    private var output = Vector.empty[RunOutput]
    private var workerEnd = Option.empty[WorkerEnd]
    private var assigned = Vector.empty[TestClassName]
    private var closed = false

    // Dropped once the run can take no more. The run's last state is then its final one.
    private var events = RunEventState.empty

    // Empty where an event was added after they were built.
    private var suitesOfOpenRun = Option.empty[RunSuites]

    // Empty where the run changed after it was built.
    private var lastState = Option.empty[RunResultState]

    private[state] def state: RunResultState = {
      val current = lastState.getOrElse {
        val suites = suitesOfOpenRun.getOrElse(RunSuites.of(events, RunStatus.Open))
        suitesOfOpenRun = Some(suites)
        stateWith(RunStatus.Open, suites)
      }
      lastState = Some(current)
      current
    }

    private[state] def renumber(newNumber: RunNumber): Unit =
      if (newNumber != number) {
        number = newNumber
        lastState = lastState.map(_.copy(number = newNumber))
      }

    def add(event: RunEvent): Unit =
      write {
        val added = events.add(event.decoded)
        output = output ++ RunResultStateBuilder.outputOf(event.decoded)
        events = added
        suitesOfOpenRun = None
      }

    def add(line: CapturedIO): Unit = write { output = output :+ RunOutput.Captured(line) }

    def addFailure(message: String): Unit = write { failures = failures :+ message }

    def end(): Unit = write(close(finalState(RunStatus.Ended)))

    def workerEnded(wroteResult: Boolean): Unit =
      write {
        val end = WorkerEnd.from(wroteResult)
        workerEnd.filter(_ != end).foreach { earlier =>
          throw new IllegalStateException(s"the run's worker has already ended ${earlier.description}")
        }
        workerEnd = Some(end)
      }

    private[scalatest] def addAssigned(classes: Iterable[TestClassName]): Unit = write { assigned = assigned ++ classes }

    private def write(change: => Unit): Unit =
      writeToModule {
        if (closed) {
          throw new IllegalStateException("the run has ended")
        }
        lastState = None
        change
      }

    private[state] def isOpen: Boolean = !closed

    private[state] def finalState(status: RunStatus): RunResultState = stateWith(status, RunSuites.of(events, status))

    private[state] def close(finalState: RunResultState): Unit = {
      closed = true
      events = RunEventState.empty
      suitesOfOpenRun = None
      lastState = Some(finalState)
    }

    private def stateWith(status: RunStatus, suites: RunSuites): RunResultState =
      RunResultState(
        TimeRange(events.startedAt, events.closing.map(_.at)),
        outcomeOf(status, suites),
        number,
        worker,
        events.starting.map(starting => RunStart(Instant.ofEpochMilli(starting.timeStamp), starting.testCount, starting.configMap)),
        discovery,
        events.closing.flatMap(_.duration),
        events.closing.flatMap(_.summary),
        suites.suites,
        failures,
        output,
        events.reportedTestResult,
        ranNoneOfItsAssignedTestClasses,
        events.testClassesNotRun.toVector.sortBy(_.value),
        complete = status == RunStatus.Ended
      )

    private def discovery: Option[TimeRange] =
      events.discoveryStarting.map { starting =>
        TimeRange(Some(Instant.ofEpochMilli(starting.timeStamp)), events.discoveryCompleted.map(completed => Instant.ofEpochMilli(completed.timeStamp)))
      }

    private def ranNoneOfItsAssignedTestClasses: Boolean =
      assigned.nonEmpty && {
        val suiteClasses = events.suiteClasses
        !assigned.exists(suiteClasses.contains)
      }

    private def outcomeOf(status: RunStatus, suites: RunSuites): Option[NodeResultState] =
      outcomeWithoutFailures(status, suites)
        .orElse(Option.when(failures.nonEmpty)(NodeResultState.Aborted(AbortCause.FailureAttached)))

    private def outcomeWithoutFailures(status: RunStatus, suites: RunSuites): Option[NodeResultState] =
      status match {
        case RunStatus.NotEnded => Some(NodeResultState.Aborted(AbortCause.NotEnded))
        case RunStatus.Open     => abnormalEndingReported
        case RunStatus.Ended    => abnormalEndingReported.orElse(abortCauseOnceEnded(suites).map(NodeResultState.Aborted(_)))
      }

    // A hand-written event stream can record how the run ended in a `RunEnded` with no `RunCompleted`, `RunStopped` or
    // `RunAborted` before it. A real one writes each `RunEnded` straight after one of those.
    private def ending: Option[RunOutcome] = events.closing.map(_.outcome).orElse(events.outcome)

    private def abnormalEndingReported: Option[NodeResultState] =
      ending.flatMap {
        case RunOutcome.Completed => None
        case RunOutcome.Stopped   => Some(NodeResultState.Stopped)
        case RunOutcome.Aborted   => Some(NodeResultState.Aborted(abortReported))
      }

    private def abortReported: AbortCause =
      events.abort.fold(AbortCause.Reported(None, None))(aborted => AbortCause.Reported(Some(aborted.message), aborted.throwable))

    private def abortCauseOnceEnded(suites: RunSuites): Option[AbortCause] =
      ending match {
        case None                                                                      => Some(AbortCause.RunNotEnded)
        case Some(RunOutcome.Completed) if workerEnd.contains(WorkerEnd.WithoutResult) => Some(AbortCause.NoWorkerResult)
        case Some(RunOutcome.Completed) if suites.hasNodeNotClosed                     => Some(AbortCause.NodeNotClosed)
        case Some(_)                                                                   => None
      }
  }

  /** Closes runs whose module or consolidation is ending. Builds every final state first, so that a throw closes none. */
  private[state] def closeAsNotEnded(openRuns: Vector[Impl]): Unit =
    openRuns.map(run => run -> run.finalState(RunStatus.NotEnded)).foreach((run, finalState) => run.close(finalState))

  private def outputOf(event: TestEventLogEvent): Option[RunOutput] =
    event match {
      case TestEventLogEvent.ScalaTestEvent(None, message: TestEvent.Message) => Some(RunOutput.Provided(Message.of(message)))
      case _                                                                  => None
    }
}
