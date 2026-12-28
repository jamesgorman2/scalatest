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

  /** @param writeToConsolidation makes a change under the consolidation's lock, or throws if the consolidation has ended */
  final class Impl private[state] (private[state] val name: ModuleName, now: () => Instant, writeToConsolidation: (=> Unit) => Unit)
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
    // In number order.
    private var runs = Vector.empty[RunResultStateBuilder.Impl]

    private[state] def state: ModuleResultState = module.copy(runs = runs.map(_.state))

    private[state] def openRuns: Vector[RunResultStateBuilder.Impl] = runs.filter(_.isOpen)

    private[state] def isEnded: Boolean = module.complete

    private[state] def consolidationEnded(): Unit = module = module.copy(consolidationEndedFirst = !isEnded)

    // The clock is read under the consolidation's lock, so that a later write never records an earlier time.
    def start(): Unit = write { module = module.copy(duration = TimeRange.startingAt(now())) }

    def end(): Unit = write(endAs(module))

    def failedToStart(message: String): Unit =
      write {
        requireNotStarted()
        endAs(module.copy(attachments = module.attachments.withFailure(message)))
      }

    def endAsNotRun(): Unit =
      write {
        requireNotStarted()
        if (module.attachments.failures.nonEmpty) {
          throw new IllegalStateException(s"a failure is attached to the module ${name.value}")
        }
        endAs(module.copy(endedAsNotRun = true))
      }

    private[scalatest] def addTestClassesNotRun(classes: Iterable[TestClassName]): Unit =
      write {
        if (module.duration.startedAt.isEmpty) {
          throw new IllegalStateException(s"the module ${name.value} has not started")
        }
        val added = classes.map(TestClassNotRun(_, NotRunReason.HaltOnFailure))
        module = module.copy(testClassesNotRun = (module.testClassesNotRun ++ added).distinct.sortBy(_.className.value))
      }

    def noTestsMatched(): Unit = write { module = module.copy(noTestsMatched = true) }

    def addRun(worker: Option[Worker]): RunResultStateBuilder = {
      val run = new RunResultStateBuilder.Impl(worker, write)
      write {
        runs = (runs :+ run).sortBy(_.worker)(ModuleResultStateBuilder.runOrder)
        runs.zipWithIndex.foreach((numbered, index) => numbered.renumber(RunNumber(index + 1)))
      }
      run
    }

    def add(line: CapturedIO): Unit = write { module = module.copy(attachments = module.attachments.withOutput(line)) }

    def addFailure(message: String): Unit = write { module = module.copy(attachments = module.attachments.withFailure(message)) }

    private def endAs(last: ModuleResultState): Unit = {
      val ended = last.copy(duration = last.duration.end(now()))
      RunResultStateBuilder.closeAsNotEnded(openRuns)
      module = ended
    }

    private def write(change: => Unit): Unit =
      writeToConsolidation {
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

  /** By fork group, then by worker index. Runs without a worker come first. */
  private val runOrder: Ordering[Option[Worker]] =
    Ordering.Option(Ordering.by[Worker, (Int, Int)](worker => (worker.forkGroup.position, worker.index.value)))
}
