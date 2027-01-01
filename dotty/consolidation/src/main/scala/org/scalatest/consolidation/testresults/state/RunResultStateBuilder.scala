package org.scalatest.consolidation.testresults.state

import java.time.Instant
import org.scalatest.consolidation.{ CapturedIO, RunEvent, Worker, WorkerResultEntry }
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
   * @param result the entries of the worker's result, or `None` if the worker did not write one. The entries have an
   *               effect only if the run then ends and none of its events says how it ended.
   * @throws java.lang.IllegalStateException if the run, its module or the consolidation has ended, or if an earlier
   *                                         call had another value
   */
  def workerEnded(result: Option[Vector[WorkerResultEntry]]): Unit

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
    private var assigned = Vector.empty[TestClassName]
    private var closed = false

    // These two are emptied when the run closes, to free memory. `lastSnapshot` then contains the run's final state.
    private var events = RunEventState.empty
    private var workerEnd = Option.empty[WorkerEnd]

    private var suitesOfOpenRun = Option.empty[RunSuites]
    private var lastSnapshot = Option.empty[RunSnapshot]

    private[state] def testClasses: RunTestClasses = snapshot.testClasses

    private[state] def state: RunResultState = snapshot.state

    private def snapshot: RunSnapshot = {
      val current = lastSnapshot.getOrElse {
        val suites = suitesOfOpenRun.getOrElse(RunSuites.of(events, RunStatus.Open, WorkerResultTests.none))
        suitesOfOpenRun = Some(suites)
        snapshotWith(RunStatus.Open, suites, WorkerResultTests.none)
      }
      lastSnapshot = Some(current)
      current
    }

    private[state] def renumber(newNumber: RunNumber): Unit =
      if (newNumber != number) {
        number = newNumber
        lastSnapshot = lastSnapshot.map(last => last.copy(state = last.state.copy(number = newNumber)))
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

    def workerEnded(result: Option[Vector[WorkerResultEntry]]): Unit =
      updateStateWith {
        val end = WorkerEnd.from(result)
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
        lastSnapshot = None
        change
      }

    private[state] def isOpen: Boolean = !closed

    private[state] def closedAs(status: RunStatus): RunSnapshot = {
      val workerResult = entriesOfLostLog(status).fold(WorkerResultTests.none)(WorkerResultTests.of(events.structure, events.executions, _))
      snapshotWith(status, RunSuites.of(events, status, workerResult), workerResult)
    }

    private def entriesOfLostLog(status: RunStatus): Option[Vector[WorkerResultEntry]] =
      (status, events.ending, workerEnd) match {
        case (RunStatus.Ended, None, Some(WorkerEnd.WithResult(entries))) => Some(entries)
        case _                                                            => None
      }

    private[state] def close(finalSnapshot: RunSnapshot): Unit = {
      closed = true
      events = RunEventState.empty
      workerEnd = None
      suitesOfOpenRun = None
      lastSnapshot = Some(finalSnapshot)
    }

    private def snapshotWith(status: RunStatus, suites: RunSuites, workerResult: WorkerResultTests): RunSnapshot = {
      val testClasses = testClassesAt(status, workerResult)
      RunSnapshot(stateWith(status, suites, testClasses), testClasses)
    }

    private def stateWith(status: RunStatus, suites: RunSuites, testClasses: RunTestClasses): RunResultState =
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
        testClasses.ranNoneOfAssigned,
        complete = status == RunStatus.Ended
      )

    private def discovery: Option[TimeRange] =
      events.discoveryStarting.map { starting =>
        TimeRange(Some(Instant.ofEpochMilli(starting.timeStamp)), events.discoveryCompleted.map(completed => Instant.ofEpochMilli(completed.timeStamp)))
      }

    private def testClassesAt(status: RunStatus, workerResult: WorkerResultTests): RunTestClasses =
      RunTestClasses(
        assigned.toSet,
        events.testClassesThatRanGiven(workerResult),
        events.testClassesReportedAsSuites,
        events.testClassesNotRun,
        if (status == RunStatus.Ended) events.ending else None,
        workerWroteResult = workerEnd.exists(_.wroteResult)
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

    private def reportedAbnormalOutcome: Option[NodeResultState] =
      events.ending.flatMap {
        case RunOutcome.Completed => None
        case RunOutcome.Stopped   => Some(NodeResultState.Stopped)
        case RunOutcome.Aborted   => Some(NodeResultState.Aborted(reportedAbort))
      }

    private def reportedAbort: AbortCause =
      events.abort.fold(AbortCause.Reported(None, None))(aborted => AbortCause.Reported(Some(aborted.message), aborted.throwable))

    private def abortCauseOfEndedRun(suites: RunSuites): Option[AbortCause] =
      events.ending match {
        case None                                                                      => Some(AbortCause.RunNotEnded)
        case Some(RunOutcome.Completed) if workerEnd.contains(WorkerEnd.WithoutResult) => Some(AbortCause.NoWorkerResult)
        case Some(RunOutcome.Completed) if suites.containsUnclosedNode                 => Some(AbortCause.NodeNotClosed)
        case Some(_)                                                                   => None
      }
  }

  /** Builds every final state before it closes a run, so that an error cannot leave only some of the runs closed. */
  private[state] def closeAsNotEnded(openRuns: Seq[Impl]): Unit =
    openRuns.map(run => run -> run.closedAs(RunStatus.NotEnded)).foreach((run, finalSnapshot) => run.close(finalSnapshot))

  /** What a run tells its module at one moment. The final snapshot is what remains of a run after it drops its events. */
  private[state] final case class RunSnapshot(state: RunResultState, testClasses: RunTestClasses)

  private def outputOf(event: TestEventLogEvent): Option[RunOutput] =
    event match {
      case TestEventLogEvent.ScalaTestEvent(None, message: TestEvent.Message) => Some(RunOutput.Provided(Message.of(message)))
      case _                                                                  => None
    }
}
