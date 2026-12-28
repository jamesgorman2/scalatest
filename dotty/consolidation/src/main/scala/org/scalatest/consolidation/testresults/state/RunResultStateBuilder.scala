package org.scalatest.consolidation.testresults.state

import java.time.Instant
import org.scalatest.consolidation.{ CapturedIO, ModuleName, RunEvent, Worker }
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

  /** @param index the run's position among its module's runs, in the order in which they were added */
  private[state] def from(recorder: Recorder, module: ModuleName, index: Int): RunResultStateBuilder = new Impl(recorder, module, index)

  final class Impl private[state] (recorder: Recorder, module: ModuleName, index: Int) extends RunResultStateBuilder {

    def add(event: RunEvent): Unit = {
      val change: RecordedRun => RecordedRun = _.withEvent(event.decoded)
      if (RunEventState.canFailANode(event.decoded))
        writeThatCanFailANode(change)
      else
        write(change)
    }

    def add(line: CapturedIO): Unit = write(_.withLine(line))

    def addFailure(message: String): Unit = writeThatCanFailANode(_.withFailure(message))

    def end(): Unit = writeThatCanFailANode(_.ended)

    def workerEnded(wroteResult: Boolean): Unit = write(_.withWorkerEnd(WorkerEnd.from(wroteResult)))

    private[scalatest] def addAssigned(classes: Iterable[TestClassName]): Unit = write(_.withAssigned(classes))

    private def write(change: RecordedRun => RecordedRun): Unit = recorder.update(_.withRunChanged(module, index)(change))

    private def writeThatCanFailANode(change: RecordedRun => RecordedRun): Unit =
      recorder.updateThatCanFailANodeOf(module)(_.withRunChanged(module, index)(change))
  }
}

/**
 * What has been recorded of one run.
 *
 * @param reportedEnding how the run's first `RunCompleted`, `RunStopped` or `RunAborted` reported that it ended
 */
private[state] final case class RecordedRun(
  worker: Option[Worker],
  events: RunEventState,
  reportedEnding: Option[RunOutcome],
  failures: Vector[String],
  output: Vector[RunOutput],
  workerEnd: Option[WorkerEnd],
  assigned: Vector[TestClassName],
  isEnded: Boolean
) {

  def requireOpen(): Unit =
    if (isEnded) {
      throw new IllegalStateException("the run has ended")
    }

  def withEvent(event: TestEventLogEvent): RecordedRun =
    copy(
      events = events.add(event),
      reportedEnding = reportedEnding.orElse(RecordedRun.endingReportedBy(event)),
      output = output ++ RecordedRun.outputOf(event)
    )

  def withLine(line: CapturedIO): RecordedRun = copy(output = output :+ RunOutput.Captured(line))

  def withFailure(message: String): RecordedRun = copy(failures = failures :+ message)

  def withWorkerEnd(end: WorkerEnd): RecordedRun =
    workerEnd match {
      case Some(earlier) if earlier != end => throw new IllegalStateException(s"the run's worker has already ended ${earlier.description}")
      case _                               => copy(workerEnd = Some(end))
    }

  def withAssigned(classes: Iterable[TestClassName]): RecordedRun = copy(assigned = assigned ++ classes)

  def ended: RecordedRun = copy(isEnded = true)

  def status(parentEnded: Boolean): RunStatus =
    if (isEnded)
      RunStatus.Ended
    else if (parentEnded)
      RunStatus.NotEnded
    else
      RunStatus.Open

  def state(number: RunNumber, status: RunStatus): RunResultState = {
    val runSuites = RunSuites.of(events, status)
    val closing = events.closing
    RunResultState(
      TimeRange(events.startedAt, closing.map(_.at)),
      outcomeOf(status, runSuites),
      number,
      worker,
      events.starting.map(starting => RunStart(Instant.ofEpochMilli(starting.timeStamp), starting.testCount, starting.configMap)),
      discovery,
      closing.flatMap(_.duration),
      closing.flatMap(_.summary),
      runSuites.suites,
      failures,
      output,
      events.reportedTestResult,
      ranNoneOfItsAssignedTestClasses,
      events.testClassesNotRun.toVector.sortBy(_.value),
      complete = isEnded
    )
  }

  private def discovery: Option[TimeRange] =
    events.discoveryStarting.map { starting =>
      TimeRange(Some(Instant.ofEpochMilli(starting.timeStamp)), events.discoveryCompleted.map(completed => Instant.ofEpochMilli(completed.timeStamp)))
    }

  private def ranNoneOfItsAssignedTestClasses: Boolean =
    assigned.nonEmpty && {
      val suiteClasses = events.suiteClasses
      !assigned.exists(suiteClasses.contains)
    }

  private def outcomeOf(status: RunStatus, runSuites: RunSuites): Option[NodeResultState] =
    outcomeWithoutFailures(status, runSuites)
      .orElse(Option.when(failures.nonEmpty)(NodeResultState.Aborted(AbortCause.FailureAttached)))

  private def outcomeWithoutFailures(status: RunStatus, runSuites: RunSuites): Option[NodeResultState] =
    status match {
      case RunStatus.NotEnded => Some(NodeResultState.Aborted(AbortCause.NotEnded))
      case RunStatus.Open     => abnormalEndingReported
      case RunStatus.Ended    => abnormalEndingReported.orElse(abortCauseOnceEnded(runSuites).map(NodeResultState.Aborted(_)))
    }

  // A hand-written event stream can record how the run ended in a `RunEnded` with no `RunCompleted`, `RunStopped` or
  // `RunAborted` before it. A real one writes each `RunEnded` straight after one of those.
  private def ending: Option[RunOutcome] = reportedEnding.orElse(events.outcome)

  private def abnormalEndingReported: Option[NodeResultState] =
    ending.flatMap {
      case RunOutcome.Completed => None
      case RunOutcome.Stopped   => Some(NodeResultState.Stopped)
      case RunOutcome.Aborted   => Some(NodeResultState.Aborted(abortReported))
    }

  private def abortReported: AbortCause =
    events.abort.fold(AbortCause.Reported(None, None))(aborted => AbortCause.Reported(Some(aborted.message), aborted.throwable))

  private def abortCauseOnceEnded(runSuites: RunSuites): Option[AbortCause] =
    ending match {
      case None                                                                        => Some(AbortCause.RunNotEnded)
      case Some(RunOutcome.Completed) if workerEnd.contains(WorkerEnd.WithoutResult) => Some(AbortCause.NoWorkerResult)
      case Some(RunOutcome.Completed) if runSuites.hasNodeNotClosed                  => Some(AbortCause.NodeNotClosed)
      case Some(_)                                                                     => None
    }
}

private[state] object RecordedRun {

  def added(worker: Option[Worker]): RecordedRun =
    RecordedRun(worker, RunEventState.empty, None, Vector.empty, Vector.empty, None, Vector.empty, isEnded = false)

  /**
   * The order in which a module's runs are numbered: by fork group, then by worker index. Runs without a worker come
   * first.
   */
  val numberingOrder: Ordering[RecordedRun] =
    Ordering.by[RecordedRun, Option[Worker]](_.worker)(Ordering.Option(Ordering.by[Worker, (Int, Int)](worker => (worker.forkGroup.position, worker.index.value))))

  private def endingReportedBy(event: TestEventLogEvent): Option[RunOutcome] =
    event match {
      case TestEventLogEvent.ScalaTestEvent(None, _: TestEvent.RunCompleted) => Some(RunOutcome.Completed)
      case TestEventLogEvent.ScalaTestEvent(None, _: TestEvent.RunStopped)   => Some(RunOutcome.Stopped)
      case TestEventLogEvent.ScalaTestEvent(None, _: TestEvent.RunAborted)   => Some(RunOutcome.Aborted)
      case _                                                                 => None
    }

  private def outputOf(event: TestEventLogEvent): Option[RunOutput] =
    event match {
      case TestEventLogEvent.ScalaTestEvent(None, message: TestEvent.Message) => Some(RunOutput.Provided(Message.of(message)))
      case _                                                                  => None
    }
}
