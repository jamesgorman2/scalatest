package org.scalatest.consolidation.testresults.state

import java.time.Instant
import org.scalatest.consolidation.{ CapturedIO, RunEvent, Worker }
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.events.{ RunOutcome, TestClassName, TestEvent, TestEventLogEvent }

trait RunResultStateBuilder extends AddIO {

  /**
   * Adds the run's next event. Add the events in the order in which the run wrote them.
   *
   * @throws java.lang.IllegalStateException if the run, its module or the consolidation has ended
   */
  def add(event: RunEvent): Unit

  /**
   * Adds the next line of output captured from the run's processes.
   *
   * @throws java.lang.IllegalStateException if the run, its module or the consolidation has ended
   */
  def add(line: CapturedIO): Unit

  /**
   * Attaches the message of a failure that belongs to the run, such as an event log that cannot be read.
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
   * Records that the run's test worker has ended.
   *
   * @param wroteResult true if the worker wrote its result before it ended
   * @throws java.lang.IllegalStateException if the run, its module or the consolidation has ended, or if an earlier
   *                                         call had the other value
   */
  def workerEnded(wroteResult: Boolean): Unit

  /**
   * Adds test classes that are assigned to the run.
   *
   * @throws java.lang.IllegalStateException if the run, its module or the consolidation has ended
   */
  private[scalatest] def addAssigned(classes: Iterable[TestClassName]): Unit
}

object RunResultStateBuilder {

  /**
   * @param updateModuleStateWith wrapper that applies the state update rules of `ModuleResultStateBuilder`.
   */
  final class Impl private[state] (private[state] val worker: Option[Worker], updateModuleStateWith: UpdateModuleResultStateWith) extends RunResultStateBuilder {

    private var number = RunNumber(1)
    private var failures = Vector.empty[String]
    private var output = Vector.empty[RunOutput]
    private var workerEnd = Option.empty[WorkerEnd]
    private var assigned = Vector.empty[TestClassName]
    private var closed = false

    // Emptied when the run closes, to free memory. `lastState` then contains the run's final state.
    private var events = RunEventState.empty

    private var suitesOfOpenRun = Option.empty[RunSuites]
    private var lastState = Option.empty[RunResultState]
    private var testClassesWhenClosed = Option.empty[RunTestClasses]

    private[state] def testClasses: RunTestClasses = testClassesWhenClosed.getOrElse(testClassesAt(RunStatus.Open))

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
      updateStateWith {
        val added = events.add(event.decoded)
        output = output ++ RunResultStateBuilder.outputOf(event.decoded)
        events = added
        suitesOfOpenRun = None
      }

    def add(line: CapturedIO): Unit = updateStateWith { output = output :+ RunOutput.Captured(line) }

    def addFailure(message: String): Unit = updateStateWith { failures = failures :+ message }

    def end(): Unit = updateStateWith(close(closedAs(RunStatus.Ended)))

    def workerEnded(wroteResult: Boolean): Unit =
      updateStateWith {
        val end = WorkerEnd.from(wroteResult)
        workerEnd.filter(_ != end).foreach { earlier =>
          throw new IllegalStateException(s"the run's worker has already ended ${earlier.description}")
        }
        workerEnd = Some(end)
      }

    private[scalatest] def addAssigned(classes: Iterable[TestClassName]): Unit = updateStateWith { assigned = assigned ++ classes }

    private def updateStateWith(change: => Unit): Unit =
      updateModuleStateWith {
        if (closed) {
          throw new IllegalStateException("the run has ended")
        }
        lastState = None
        change
      }

    private[state] def isOpen: Boolean = !closed

    private[state] def closedAs(status: RunStatus): ClosedRun = ClosedRun(stateWith(status, RunSuites.of(events, status)), testClassesAt(status))

    private[state] def close(closedRun: ClosedRun): Unit = {
      closed = true
      events = RunEventState.empty
      suitesOfOpenRun = None
      lastState = Some(closedRun.state)
      testClassesWhenClosed = Some(closedRun.testClasses)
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
        testClassesAt(status).ranNoneOfAssigned,
        events.testClassesNotRun.toVector.sortBy(_.value),
        complete = status == RunStatus.Ended
      )

    private def discovery: Option[TimeRange] =
      events.discoveryStarting.map { starting =>
        TimeRange(Some(Instant.ofEpochMilli(starting.timeStamp)), events.discoveryCompleted.map(completed => Instant.ofEpochMilli(completed.timeStamp)))
      }

    private def testClassesAt(status: RunStatus): RunTestClasses =
      RunTestClasses(
        assigned.toSet,
        events.testClassesStarted.toSet,
        events.testClassesReportedAsSuites,
        events.testClassesNotRun,
        if (status == RunStatus.Ended) ending else None,
        workerWroteResult = workerEnd.contains(WorkerEnd.WithResult)
      )

    private def outcomeOf(status: RunStatus, suites: RunSuites): Option[NodeResultState] =
      outcomeWithoutFailures(status, suites)
        .orElse(Option.when(failures.nonEmpty)(NodeResultState.Aborted(AbortCause.FailureAttached)))

    private def outcomeWithoutFailures(status: RunStatus, suites: RunSuites): Option[NodeResultState] =
      status match {
        case RunStatus.NotEnded => Some(NodeResultState.Aborted(AbortCause.NotEnded))
        case RunStatus.Open     => reportedAbnormalOutcome
        case RunStatus.Ended    => reportedAbnormalOutcome.orElse(abortCauseOfEndedRun(suites).map(NodeResultState.Aborted(_)))
      }

    // A hand-written event stream can contain a `RunEnded` event without the closing event that a run writes before it.
    private def ending: Option[RunOutcome] = events.closing.map(_.outcome).orElse(events.outcome)

    private def reportedAbnormalOutcome: Option[NodeResultState] =
      ending.flatMap {
        case RunOutcome.Completed => None
        case RunOutcome.Stopped   => Some(NodeResultState.Stopped)
        case RunOutcome.Aborted   => Some(NodeResultState.Aborted(reportedAbort))
      }

    private def reportedAbort: AbortCause =
      events.abort.fold(AbortCause.Reported(None, None))(aborted => AbortCause.Reported(Some(aborted.message), aborted.throwable))

    private def abortCauseOfEndedRun(suites: RunSuites): Option[AbortCause] =
      ending match {
        case None                                                                      => Some(AbortCause.RunNotEnded)
        case Some(RunOutcome.Completed) if workerEnd.contains(WorkerEnd.WithoutResult) => Some(AbortCause.NoWorkerResult)
        case Some(RunOutcome.Completed) if suites.containsUnclosedNode                 => Some(AbortCause.NodeNotClosed)
        case Some(_)                                                                   => None
      }
  }

  /** Builds every final state before it closes a run, so that an error cannot leave only some of the runs closed. */
  private[state] def closeAsNotEnded(openRuns: Seq[Impl]): Unit =
    openRuns.map(run => run -> run.closedAs(RunStatus.NotEnded)).foreach((run, closedRun) => run.close(closedRun))

  /** What remains of a run after it drops its events. */
  private[state] final case class ClosedRun(state: RunResultState, testClasses: RunTestClasses)

  private def outputOf(event: TestEventLogEvent): Option[RunOutput] =
    event match {
      case TestEventLogEvent.ScalaTestEvent(None, message: TestEvent.Message) => Some(RunOutput.Provided(Message.of(message)))
      case _                                                                  => None
    }
}
