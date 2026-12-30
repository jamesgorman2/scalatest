package org.scalatest.consolidation.testresults.state

import java.time.Instant
import org.scalatest.consolidation.{ CapturedIO, ModuleName, Worker }
import org.scalatest.consolidation.testresults.state.NodeResultState.NotRunReason
import org.scalatest.events.TestClassName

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
   * @throws java.lang.IllegalStateException if the module has started or has a failure attached, or if the module or
   *                                         the consolidation has ended
   */
  def endAsNotRun(): Unit

  /**
   * Adds test classes of the module that did not run, each with the reason `HaltOnFailure`. A class that is added more
   * than once is recorded once. This does not end the module or set its outcome.
   *
   * @throws java.lang.IllegalStateException if the module has not started, or if the module or the consolidation has
   *                                         ended
   */
  private[scalatest] def addTestClassesNotRun(classes: Iterable[TestClassName]): Unit

  /**
   * Adds planned test classes: those that the module is to run. The module need not have started.
   *
   * What became of each planned test class is decided once, when `workersEnded` is called or when the module or the
   * consolidation ends, whichever is first. If the module ends as not run, its planned test classes are not shown.
   *
   * @throws java.lang.IllegalStateException if what became of the test classes is already decided, or if the module or
   *                                         the consolidation has ended
   */
  private[scalatest] def addTestClasses(classes: Iterable[TestClassName]): Unit

  /**
   * Adds the test classes assigned to a test worker in which no run existed, such as one whose process ended before its
   * run started.
   *
   * @throws java.lang.IllegalStateException if what became of the test classes is already decided, or if the module or
   *                                         the consolidation has ended
   */
  private[scalatest] def addAssignedWithoutRun(classes: Iterable[TestClassName]): Unit

  /**
   * Records that the test classes assigned to one test worker are unknown. A failure that contains the message is
   * attached only when what became of the planned test classes is decided, and only if some of them cannot be accounted
   * for.
   *
   * @param message why the test classes are unknown
   * @throws java.lang.IllegalStateException if what became of the test classes is already decided, or if the module or
   *                                         the consolidation has ended
   */
  private[scalatest] def addUnreadableAssignment(message: String): Unit

  /**
   * Records that the module's last test worker has ended, and decides what became of each planned test class. Before
   * calling this, end every run of the module, and give the assigned test classes of every test worker.
   *
   * @param halted true if the build tool had halted on a failure by then
   * @throws java.lang.IllegalStateException if a run of the module has not ended, if what became of the test classes is
   *                                         already decided, or if the module or the consolidation has ended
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
   * @throws java.lang.IllegalStateException if `workersEnded` was called, or if the module or the consolidation has
   *                                         ended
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
        testClassesNotRun = Vector.empty,
        endedAsNotRun = false,
        noTestsMatched = false,
        consolidationEndedFirst = false
      )
    private var runs = Vector.empty[RunResultStateBuilder.Impl]
    private var testClasses = ModuleTestClasses.none
    private var testClassesAreDecided = false

    private[state] def state: ModuleResultState = module.copy(runs = runs.map(_.state))

    private[state] def openRuns: Vector[RunResultStateBuilder.Impl] = runs.filter(_.isOpen)

    private[state] def isEnded: Boolean = module.complete

    /** Every run of the module must be closed. */
    private[state] def markConsolidationEnded(): Unit = {
      module = module.copy(consolidationEndedFirst = true)
      decideTestClassesIfUndecided()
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
        if (module.attachments.failures.nonEmpty) {
          throw new IllegalStateException(s"a failure is attached to the module ${name.value}")
        }
        endWith(module.copy(endedAsNotRun = true, testClassesNotRun = Vector.empty))
      }

    private[scalatest] def addTestClassesNotRun(classes: Iterable[TestClassName]): Unit =
      updateStateWith {
        if (module.duration.startedAt.isEmpty) {
          throw new IllegalStateException(s"the module ${name.value} has not started")
        }
        module = withTestClassesNotRun(classes.map(TestClassNotRun(_, NotRunReason.HaltOnFailure)))
      }

    private[scalatest] def addTestClasses(classes: Iterable[TestClassName]): Unit =
      updateTestClassesWith(testClasses.copy(planned = testClasses.planned ++ classes))

    private[scalatest] def addAssignedWithoutRun(classes: Iterable[TestClassName]): Unit =
      updateTestClassesWith(testClasses.copy(assignedWithoutRun = testClasses.assignedWithoutRun ++ classes))

    private[scalatest] def addUnreadableAssignment(message: String): Unit =
      updateTestClassesWith(testClasses.copy(unreadableAssignments = testClasses.unreadableAssignments :+ message))

    private[scalatest] def workersEnded(halted: Boolean): Unit =
      updateStateWith {
        requireTestClassesUndecided()
        if (openRuns.nonEmpty) {
          throw new IllegalStateException(s"a run of the module ${name.value} has not ended")
        }
        decideTestClasses(halted)
      }

    def noTestsMatched(): Unit = updateStateWith { module = module.copy(noTestsMatched = true) }

    def addRun(worker: Option[Worker]): RunResultStateBuilder = {
      val run = new RunResultStateBuilder.Impl(worker, updateStateWith)
      updateStateWith {
        requireTestClassesUndecided()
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
      decideTestClassesIfUndecided()
    }

    private def updateTestClassesWith(changed: => ModuleTestClasses): Unit =
      updateStateWith {
        requireTestClassesUndecided()
        testClasses = changed
      }

    private def requireTestClassesUndecided(): Unit =
      if (testClassesAreDecided) {
        throw new IllegalStateException(s"what became of the test classes of the module ${name.value} is already decided")
      }

    private def decideTestClassesIfUndecided(): Unit =
      if (!testClassesAreDecided && !module.endedAsNotRun) {
        decideTestClasses(halted = false)
      }

    private def decideTestClasses(halted: Boolean): Unit = {
      val decision = testClasses.copy(runs = runs.map(_.testClasses)).decide(halted)
      module = withTestClassesNotRun(decision.notRun).copy(attachments = decision.failure.fold(module.attachments)(module.attachments.withFailure))
      testClassesAreDecided = true
    }

    private def withTestClassesNotRun(added: Iterable[TestClassNotRun]): ModuleResultState =
      module.copy(testClassesNotRun = (module.testClassesNotRun ++ added).distinctBy(_.className).sortBy(_.className.value))

    private def updateStateWith(change: => Unit): Unit =
      updateRootStateWith {
        if (isEnded) {
          throw new IllegalStateException(s"the module ${name.value} has ended")
        }
        change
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
