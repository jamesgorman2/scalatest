package org.scalatest.consolidation.testresults.state

import java.time.Instant
import org.scalatest.consolidation.{ CapturedIO, ModuleName, Worker }
import org.scalatest.events.TestClassName

/**
 * Records the result of one module.
 *
 * Until the module's test workers, the module or the consolidation have ended, the module's state lists each planned test
 * class that is waiting: no run has started on it or reported it as a suite.
 *
 * Once the module's test workers, the module or the consolidation have ended, the module's state lists each planned test
 * class that is not run, with the reason. If `addUnreadableAssignment` was called, it can then be impossible to tell
 * whether a planned test class ran. The list of test classes that are not run does not contain such a test class.
 * Instead, the module has one failure that names every such test class and contains every message given to
 * `addUnreadableAssignment`.
 *
 * If the module ends as not run, the list of test classes that are not run is empty and there is no such failure.
 */
trait ModuleResultStateBuilder extends AddIO {

  /**
   * Records the module's start time. If the module has already started, the new start time replaces the earlier one.
   *
   * @throws java.lang.IllegalStateException if the module or the consolidation has ended
   */
  def start(): Unit

  /**
   * Ends the module and records its end time. Each run that has not ended is then aborted.
   *
   * @throws java.lang.IllegalStateException if the module or the consolidation has ended
   */
  def end(): Unit

  /**
   * Ends a module that could not start, such as a module whose check failed, and attaches the failure message. Records
   * an end time but not a start time.
   *
   * @throws java.lang.IllegalStateException if the module has started, or if the module or the consolidation has ended
   */
  def failedToStart(message: String): Unit

  /**
   * Ends a module that the build tool did not start because of a failure elsewhere. Its outcome is `NotRun`, with the
   * reason `HaltOnFailure`. Records an end time but not a start time.
   *
   * @throws java.lang.IllegalStateException if the module has started or has a failure, or if the module or the
   *                                         consolidation has ended
   */
  def endAsNotRun(): Unit

  /**
   * Adds planned test classes: those that the module is to run. The module need not have started. After this call the
   * module's test classes are known, even if `classes` is empty.
   *
   * @throws java.lang.IllegalStateException if the workers, the module or the consolidation have ended
   */
  private[scalatest] def addTestClasses(classes: Iterable[TestClassName]): Unit

  /**
   * Adds the test classes assigned to a test worker in which no run existed, such as one whose process ended before its
   * run started.
   *
   * @throws java.lang.IllegalStateException if the workers, the module or the consolidation have ended
   */
  private[scalatest] def addAssignedWithoutRun(classes: Iterable[TestClassName]): Unit

  /**
   * Records that the test classes assigned to one test worker are unknown.
   *
   * @param message why the test classes are unknown
   * @throws java.lang.IllegalStateException if the workers, the module or the consolidation have ended
   */
  private[scalatest] def addUnreadableAssignment(message: String): Unit

  /**
   * Records that the module's last test worker has ended. Before calling this, end every run of the module. For each test
   * worker, also add the test classes assigned to it, or call `addUnreadableAssignment` if they are unknown.
   *
   * @param halted true if the build tool had halted on a failure by then
   * @throws java.lang.IllegalStateException if a run of the module has not ended, or if the workers, the module or the
   *                                         consolidation have ended
   */
  private[scalatest] def workersEnded(halted: Boolean): Unit

  /**
   * Records that the filter arguments left the module without a test result. This does not end the module.
   *
   * @throws java.lang.IllegalStateException if the module or the consolidation has ended
   */
  def noTestsMatched(): Unit

  /**
   * Adds a run and returns its builder.
   *
   * @param worker the test worker of the run, if it has one
   * @throws java.lang.IllegalStateException if the workers, the module or the consolidation have ended
   */
  def addRun(worker: Option[Worker]): RunResultStateBuilder

  /**
   * Attaches a line of captured output that does not belong to a run, such as output from the build tool's test
   * discovery.
   *
   * @throws java.lang.IllegalStateException if the module or the consolidation has ended
   */
  def add(line: CapturedIO): Unit

  /**
   * Attaches the message of a failure that does not belong to a run, such as the module's tests failing to start.
   *
   * @throws java.lang.IllegalStateException if the module or the consolidation has ended
   */
  def addFailure(message: String): Unit
}

object ModuleResultStateBuilder {

  /**
   * @param updateRootStateWith wrapper that applies the state update rules of `ConsolidatedTestResultStateBuilder`.
   */
  final class Impl private[state] (private[state] val name: ModuleName, now: () => Instant, updateRootStateWith: UpdateConsolidatedTestResultStateWith)
    extends ModuleResultStateBuilder {

    private var module =
      ModuleResultState(
        TimeRange.unmeasured,
        Attachments.none,
        name,
        runs = Vector.empty,
        testClassesAreKnown = false,
        waitingTestClasses = Vector.empty,
        testClassesNotRun = Vector.empty,
        endedAsNotRun = false,
        noTestsMatched = false,
        consolidationEndedFirst = false
      )
    private var runs = Vector.empty[RunResultStateBuilder.Impl]
    private var testClasses = ModuleTestClasses.none
    private var lastState = Option.empty[ModuleResultState]

    private[state] def state: ModuleResultState = {
      val current = lastState.getOrElse(build())
      lastState = Some(current)
      current
    }

    private def build(): ModuleResultState = {
      val current = testClasses.copy(runs = runs.map(_.testClasses))
      val waitingHasEnded = testClasses.workersHaveEnded || module.complete || module.consolidationEndedFirst
      val reportsNotRun = waitingHasEnded && !module.endedAsNotRun
      val failure = if (reportsNotRun) current.failure else None
      module.copy(
        attachments = failure.fold(module.attachments)(module.attachments.withFailure),
        runs = runs.map(_.state),
        testClassesAreKnown = current.areKnown,
        waitingTestClasses = if (waitingHasEnded) Vector.empty else current.neitherRanNorReported,
        testClassesNotRun = if (reportsNotRun) current.notRun else Vector.empty
      )
    }

    private[state] def openRuns: Vector[RunResultStateBuilder.Impl] = runs.filter(_.isOpen)

    private[state] def isEnded: Boolean = module.complete

    private[state] def markConsolidationEnded(): Unit = {
      module = module.copy(consolidationEndedFirst = true)
      lastState = None
    }

    // `now` must be called while the consolidation's lock is held, so that a later write cannot record an earlier time.
    def start(): Unit = updateStateWith { module = module.copy(duration = TimeRange.startingAt(now())) }

    def end(): Unit = updateStateWith(endWith(module))

    def failedToStart(message: String): Unit =
      updateStateWith {
        requireNotStarted()
        endWith(module.copy(attachments = module.attachments.withFailure(message)))
      }

    def endAsNotRun(): Unit =
      updateStateWith {
        requireNotStarted()
        if (state.attachments.failures.nonEmpty) {
          throw new IllegalStateException(s"the module ${name.value} has a failure")
        }
        endWith(module.copy(endedAsNotRun = true))
      }

    private[scalatest] def addTestClasses(classes: Iterable[TestClassName]): Unit =
      updateTestClassesWith(testClasses.withPlanned(classes))

    private[scalatest] def addAssignedWithoutRun(classes: Iterable[TestClassName]): Unit =
      updateTestClassesWith(testClasses.copy(assignedWithoutRun = testClasses.assignedWithoutRun ++ classes))

    private[scalatest] def addUnreadableAssignment(message: String): Unit =
      updateTestClassesWith(testClasses.copy(unreadableAssignments = testClasses.unreadableAssignments :+ message))

    private[scalatest] def workersEnded(halted: Boolean): Unit =
      updateTestClassesWith {
        if (openRuns.nonEmpty) {
          throw new IllegalStateException(s"a run of the module ${name.value} has not ended")
        }
        testClasses.copy(haltedWhenWorkersEnded = Some(halted))
      }

    def noTestsMatched(): Unit = updateStateWith { module = module.copy(noTestsMatched = true) }

    def addRun(worker: Option[Worker]): RunResultStateBuilder = {
      val run = new RunResultStateBuilder.Impl(worker, updateStateWith)
      updateStateWith {
        requireWorkersNotEnded()
        runs = (runs :+ run).sortBy(_.worker)(ModuleResultStateBuilder.runOrder)
        runs.zipWithIndex.foreach((numbered, index) => numbered.renumber(RunNumber(index + 1)))
      }
      run
    }

    def add(line: CapturedIO): Unit = updateStateWith { module = module.copy(attachments = module.attachments.withOutput(line)) }

    def addFailure(message: String): Unit = updateStateWith { module = module.copy(attachments = module.attachments.withFailure(message)) }

    private def endWith(finalState: ModuleResultState): Unit = {
      val ended = finalState.copy(duration = finalState.duration.end(now()))
      RunResultStateBuilder.closeAsNotEnded(openRuns)
      module = ended
    }

    private def updateTestClassesWith(changed: => ModuleTestClasses): Unit =
      updateStateWith {
        requireWorkersNotEnded()
        testClasses = changed
      }

    private def requireWorkersNotEnded(): Unit =
      if (testClasses.workersHaveEnded) {
        throw new IllegalStateException(s"the workers of the module ${name.value} have ended")
      }

    private def updateStateWith(change: => Unit): Unit =
      updateRootStateWith {
        if (isEnded) {
          throw new IllegalStateException(s"the module ${name.value} has ended")
        }
        change
        // Cleared after the change, because a change can itself read the state.
        lastState = None
      }

    private def requireNotStarted(): Unit =
      if (module.duration.startedAt.nonEmpty) {
        throw new IllegalStateException(s"the module ${name.value} has started")
      }
  }

  private val runOrder: Ordering[Option[Worker]] =
    Ordering.Option(Ordering.by[Worker, (Int, Int)](worker => (worker.forkGroup.position, worker.index.value)))
}

private[state] type UpdateModuleResultStateWith = (=> Unit) => Unit
