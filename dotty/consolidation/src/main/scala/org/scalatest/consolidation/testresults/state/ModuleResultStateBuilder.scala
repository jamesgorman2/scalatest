package org.scalatest.consolidation.testresults.state

import java.time.Instant
import org.scalatest.consolidation.{ CapturedIO, ModuleName, Worker }
import org.scalatest.consolidation.testresults.state.NodeResultState.NotRunReason
import org.scalatest.events.TestClassName

/** Records one module of a consolidation. */
trait ModuleResultStateBuilder extends AddIO {

  /**
   * Records the module's start time. A module started again takes the later start time.
   *
   * @throws java.lang.IllegalStateException if the module or the consolidation has ended
   */
  def start(): Unit

  /**
   * Records the module's end time.
   *
   * @throws java.lang.IllegalStateException if the module or the consolidation has ended
   */
  def end(): Unit

  /**
   * Attaches the message of the failure that stopped the module starting, such as a check on it failing before anything
   * ran, and ends the module. It records the module's end time and no start time.
   *
   * @throws java.lang.IllegalStateException if the module has started, the module has ended or the consolidation has
   *                                         ended
   */
  def failedToStart(message: String): Unit

  /**
   * Ends a module that the build tool did not start because of a failure elsewhere, with the outcome `NotRun` and the
   * reason `HaltOnFailure`. Records the module's end time and no start time.
   *
   * @throws java.lang.IllegalStateException if the module has started, a failure is attached to the module, the module
   *                                         has ended or the consolidation has ended
   */
  def endAsNotRun(): Unit

  /**
   * Adds the module's test classes that did not run, each with the reason `HaltOnFailure`. A class added more than once
   * is kept once. Does not end the module or give it an outcome.
   *
   * @throws java.lang.IllegalStateException if the module has not started, the module has ended or the consolidation
   *                                         has ended
   */
  private[scalatest] def addTestClassesNotRun(classes: Iterable[TestClassName]): Unit

  /**
   * Attaches the message of a fatal error and ends the module, whether or not it has started, without calling the
   * function given to [[ConsolidatedTestResultStateBuilder#onFailure]].
   *
   * @throws java.lang.IllegalStateException if the module or the consolidation has ended
   */
  def endedByFatalError(message: String): Unit

  /**
   * Does not end the module.
   *
   * @throws java.lang.IllegalStateException if the module or the consolidation has ended
   */
  def noTestsMatched(): Unit

  /**
   * Adds a run and returns its builder.
   *
   * @param worker the worker the run ran in
   * @throws java.lang.IllegalStateException if the module or the consolidation has ended
   */
  def addRun(worker: Option[Worker]): RunResultStateBuilder

  /**
   * Attaches a line captured from a runner that is not a run, such as a build tool's discovery runner.
   *
   * @throws java.lang.IllegalStateException if the module or the consolidation has ended
   */
  def add(line: CapturedIO): Unit

  /**
   * Attaches the message of a failure that belongs to none of the module's runs, such as its tests not starting.
   *
   * @throws java.lang.IllegalStateException if the module or the consolidation has ended
   */
  def addFailure(message: String): Unit
}

object ModuleResultStateBuilder {

  private[state] def from(recorder: Recorder, name: ModuleName): ModuleResultStateBuilder = new Impl(recorder, name)

  final class Impl private[state] (recorder: Recorder, name: ModuleName) extends ModuleResultStateBuilder {

    // The clock is read under the consolidation's lock, so that a later write never records an earlier time.
    def start(): Unit = write(_.started(recorder.now()))

    def end(): Unit = writeThatCanFailANode(_.ended(recorder.now()))

    def failedToStart(message: String): Unit = writeThatCanFailANode(_.failedToStart(message, recorder.now()))

    // Ending the module fails any run of it that is still open.
    def endAsNotRun(): Unit = writeThatCanFailANode(_.endedAsNotRun(recorder.now()))

    private[scalatest] def addTestClassesNotRun(classes: Iterable[TestClassName]): Unit = write(_.withTestClassesNotRun(classes))

    // One write, because ending the module also fails its open runs, and those failures must not count as ordinary ones.
    def endedByFatalError(message: String): Unit = write(_.withFailure(message).ended(recorder.now()))

    def noTestsMatched(): Unit = write(_.withNoTestsMatched)

    def addRun(worker: Option[Worker]): RunResultStateBuilder = RunResultStateBuilder.from(recorder, name, recorder.write(_.withRunAdded(name, worker)))

    def add(line: CapturedIO): Unit = write(_.withOutput(line))

    def addFailure(message: String): Unit = writeThatCanFailANode(_.withFailure(message))

    private def write(change: RecordedModule => RecordedModule): Unit = recorder.update(_.withModuleChanged(name)(change))

    private def writeThatCanFailANode(change: RecordedModule => RecordedModule): Unit =
      recorder.updateThatCanFailANodeOf(name)(_.withModuleChanged(name)(change))
  }
}

/** @param runs the module's runs, in the order in which they were added */
private[state] final case class RecordedModule(
  name:              ModuleName,
  duration:          TimeRange,
  attachments:       Attachments,
  runs:              Vector[RecordedRun],
  testClassesNotRun: Set[TestClassName],
  isEndedAsNotRun:   Boolean,
  noTestsMatched:    Boolean
) {

  def isEnded: Boolean = duration.endedAt.nonEmpty

  def requireOpen(): Unit =
    if (isEnded) {
      throw new IllegalStateException(s"the module ${name.value} has ended")
    }

  def started(at: Instant): RecordedModule = copy(duration = TimeRange.startingAt(at))

  def ended(at: Instant): RecordedModule = copy(duration = duration.end(at))

  def failedToStart(message: String, at: Instant): RecordedModule = {
    requireNotStarted()
    withFailure(message).ended(at)
  }

  def endedAsNotRun(at: Instant): RecordedModule = {
    requireNotStarted()
    if (attachments.failures.nonEmpty) {
      throw new IllegalStateException(s"a failure is attached to the module ${name.value}")
    }
    copy(isEndedAsNotRun = true).ended(at)
  }

  def withTestClassesNotRun(classes: Iterable[TestClassName]): RecordedModule = {
    if (duration.startedAt.isEmpty) {
      throw new IllegalStateException(s"the module ${name.value} has not started")
    }
    copy(testClassesNotRun = testClassesNotRun ++ classes)
  }

  def testClassesNotRunInNameOrder: Vector[TestClassNotRun] =
    testClassesNotRun.toVector.sortBy(_.value).map(TestClassNotRun(_, NotRunReason.HaltOnFailure))

  def withNoTestsMatched: RecordedModule = copy(noTestsMatched = true)

  def withRun(worker: Option[Worker]): RecordedModule = copy(runs = runs :+ RecordedRun.added(worker))

  def withOutput(line: CapturedIO): RecordedModule = copy(attachments = attachments.withOutput(line))

  def withFailure(message: String): RecordedModule = copy(attachments = attachments.withFailure(message))

  def withRunChanged(index: Int)(change: RecordedRun => RecordedRun): RecordedModule = {
    val run = runs(index)
    run.requireOpen()
    copy(runs = runs.updated(index, change(run)))
  }

  private def requireNotStarted(): Unit =
    if (duration.startedAt.nonEmpty) {
      throw new IllegalStateException(s"the module ${name.value} has started")
    }
}

private[state] object RecordedModule {

  def added(name: ModuleName): RecordedModule =
    RecordedModule(
      name,
      TimeRange.unmeasured,
      Attachments.none,
      runs = Vector.empty,
      testClassesNotRun = Set.empty,
      isEndedAsNotRun = false,
      noTestsMatched = false
    )
}
