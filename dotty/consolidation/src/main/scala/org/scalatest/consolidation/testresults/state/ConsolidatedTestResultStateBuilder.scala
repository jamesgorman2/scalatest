package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.{ CapturedIO, ModuleName, ModuleSelector, Worker }

import java.time.Instant

trait AddIO {
  def add(line: CapturedIO): Unit
}

/** Records one consolidation. Threads can share it, and the module and run builders it gives, without synchronizing. */
trait ConsolidatedTestResultStateBuilder extends AddIO {

  /** The current state, without waiting for writes in flight. */
  def state: ConsolidatedTestResultState

  /** @throws java.lang.IllegalStateException if the consolidation has ended */
  def add(selector: ModuleSelector): Unit

  /**
   * Returns the named module's builder, created on first use.
   *
   * @throws java.lang.IllegalStateException if the module does not exist yet and the consolidation has ended
   */
  def module(name: ModuleName): ModuleResultStateBuilder

  /**
   * Attaches IO to the root.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended
   */
  def add(line: CapturedIO): Unit

  /**
   * Attaches IO to the named module, which is added if it does not exist yet, or to the root if that module has ended.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended
   */
  def addToModuleOrRoot(name: ModuleName, line: CapturedIO): Unit

  /**
   * Attaches a failure message to the root.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended
   */
  def addFailure(message: String): Unit

  /**
   * Gives a function to call at each failure recorded from now on. It replaces any function given earlier.
   *
   * The function is called after a failure is attached to the root. It is also called after each of these, where the
   * module has then failed:
   * - an event reports that a test, suite or run of the module did not complete normally;
   * - a failure is attached to the module or a run of it;
   * - the module or a run of it ends.
   *
   * So it can be called more than once for one failure. Neither [[ModuleResultStateBuilder#endedByFatalError]] nor the
   * end of the consolidation calls it, though the end of the consolidation fails each module that is still open.
   *
   * Each call is on the thread that records the failure, before that thread's write returns. Several threads can call
   * the function at once. No lock of the consolidation is held, so the function can read and write the consolidation.
   *
   * The function must not throw, and must not wait for a test worker or for a task of the build tool. It must allow for
   * a nested call: where it makes a change listed above, it is called again before its first call has returned.
   */
  def onFailure(function: () => Unit): Unit

  /**
   * Records the consolidation's end time.
   *
   * @throws java.lang.IllegalStateException if the consolidation has already ended
   */
  def end(): Unit
}

object ConsolidatedTestResultStateBuilder {

  /** @param now the clock from which the consolidation reads every time it records */
  def start(buildTool: BuildTool, now: () => Instant): ConsolidatedTestResultStateBuilder =
    new Impl(new Recorder(RecordedConsolidation.started(buildTool, now()), now))

  final class Impl private[state] (recorder: Recorder) extends ConsolidatedTestResultStateBuilder {

    // Guarded by the recorder's lock, so that a module's builder exists exactly when the module is recorded.
    private var moduleBuilders: Map[ModuleName, ModuleResultStateBuilder] = Map.empty

    def state: ConsolidatedTestResultState = recorder.stateOf(recorder.recorded)

    def add(selector: ModuleSelector): Unit = recorder.update(_.withSelector(selector))

    def module(name: ModuleName): ModuleResultStateBuilder =
      recorder.locked {
        moduleBuilders.getOrElse(name, {
          recorder.update(_.withModuleAdded(name))
          val added = ModuleResultStateBuilder.from(recorder, name)
          moduleBuilders = moduleBuilders.updated(name, added)
          added
        })
      }

    def add(line: CapturedIO): Unit = recorder.update(_.withOutput(line))

    def addToModuleOrRoot(name: ModuleName, line: CapturedIO): Unit =
      recorder.locked {
        if (recorder.recorded.modules.get(name).exists(_.isEnded))
          add(line)
        else
          module(name).add(line)
      }

    def addFailure(message: String): Unit = recorder.updateThatCanFailANode(_.withFailure(message))(_.attachments.failures.nonEmpty)

    def onFailure(function: () => Unit): Unit = recorder.onFailure(function)

    def end(): Unit = recorder.update(_.ended(recorder.now()))
  }
}

/**
 * Holds what has been recorded of one consolidation.
 *
 * Writes are serialized on this recorder's lock, and each publishes a new immutable snapshot, so that a reader takes
 * one consistent snapshot without the lock and without waiting for writes in flight.
 *
 * @param now the clock from which every builder of the consolidation reads the times it records
 */
private[state] final class Recorder(initial: RecordedConsolidation, val now: () => Instant) {

  @volatile private var current: RecordedConsolidation = initial

  // Guarded by this recorder's lock, so that the function is called for exactly the failures recorded after it was given.
  private var callAtFailure: Option[() => Unit] = None

  // Threads that race may each derive a state, and the last to write may store the state of an older snapshot. Each
  // thread still returns the state of its own snapshot, and derives it again where this holds another snapshot's state.
  @volatile private var derived: Option[DerivedState] = None

  def recorded: RecordedConsolidation = current

  def stateOf(recorded: RecordedConsolidation): ConsolidatedTestResultState = {
    val earlier = derived
    earlier.filter(_.recorded eq recorded).getOrElse {
      val next = DerivedState.of(recorded, earlier.fold(Map.empty[RunKey, DerivedRun])(_.runs))
      derived = Some(next)
      next
    }.state
  }

  def onFailure(function: () => Unit): Unit = locked { callAtFailure = Some(function) }

  /** Applies a change and returns what it gives. A change that throws records nothing. */
  def write[A](change: RecordedConsolidation => (RecordedConsolidation, A)): A =
    synchronized {
      val (next, result) = change(current)
      current = next
      result
    }

  def update(change: RecordedConsolidation => RecordedConsolidation): Unit = write(recorded => (change(recorded), ()))

  /**
   * Applies a change, then calls the function given to `onFailure`, if any, where `hasFailed` is true of the state that
   * the change leaves. Never call this with the lock held: the function runs on this thread, so it would run under the
   * lock.
   */
  def updateThatCanFailANode(change: RecordedConsolidation => RecordedConsolidation)(hasFailed: ConsolidatedTestResultState => Boolean): Unit = {
    val (changed, function) = write { recorded =>
      val next = change(recorded)
      (next, (next, callAtFailure))
    }
    // Checks the state this change left. The latest state can already hold a fatal error's failure from another thread.
    function.filter(_ => hasFailed(stateOf(changed))).foreach(call => call())
  }

  def updateThatCanFailANodeOf(name: ModuleName)(change: RecordedConsolidation => RecordedConsolidation): Unit =
    updateThatCanFailANode(change)(_.modules.exists(module => module.name == name && module.failed))

  def locked[A](body: => A): A = synchronized(body)
}

private[state] final case class RecordedConsolidation(
  duration:    TimeRange,
  attachments: Attachments,
  buildTool:   BuildTool,
  selectors:   Vector[ModuleSelector],
  modules:     Map[ModuleName, RecordedModule]
) {

  def isEnded: Boolean = duration.endedAt.nonEmpty

  def withSelector(selector: ModuleSelector): RecordedConsolidation = {
    requireOpen()
    copy(selectors = selectors :+ selector)
  }

  def withOutput(line: CapturedIO): RecordedConsolidation = {
    requireOpen()
    copy(attachments = attachments.withOutput(line))
  }

  def withFailure(message: String): RecordedConsolidation = {
    requireOpen()
    copy(attachments = attachments.withFailure(message))
  }

  def ended(at: Instant): RecordedConsolidation = {
    requireOpen()
    copy(duration = duration.end(at))
  }

  def withModuleAdded(name: ModuleName): RecordedConsolidation = {
    requireOpen()
    copy(modules = modules.updated(name, RecordedModule.added(name)))
  }

  def withModuleChanged(name: ModuleName)(change: RecordedModule => RecordedModule): RecordedConsolidation = {
    requireOpen()
    val module = modules(name)
    module.requireOpen()
    copy(modules = modules.updated(name, change(module)))
  }

  /** Returns the run's position among the module's runs, in the order in which they were added. */
  def withRunAdded(name: ModuleName, worker: Option[Worker]): (RecordedConsolidation, Int) = {
    val index = modules(name).runs.size
    (withModuleChanged(name)(_.withRun(worker)), index)
  }

  def withRunChanged(name: ModuleName, index: Int)(change: RecordedRun => RecordedRun): RecordedConsolidation =
    withModuleChanged(name)(_.withRunChanged(index)(change))

  private def requireOpen(): Unit =
    if (isEnded) {
      throw new IllegalStateException("the consolidation has ended")
    }
}

private[state] object RecordedConsolidation {

  def started(buildTool: BuildTool, at: Instant): RecordedConsolidation =
    RecordedConsolidation(TimeRange.startingAt(at), Attachments.none, buildTool, Vector.empty, Map.empty)
}

private[state] final case class RunKey(module: ModuleName, index: Int)

private[state] final case class DerivedRun(recorded: RecordedRun, status: RunStatus, state: RunResultState)

/**
 * The state derived from one snapshot.
 *
 * @param runs the state of each run, kept so that a later snapshot that holds the same run, with the same status,
 *             reuses its state rather than building the run's suites again
 */
private[state] final case class DerivedState(recorded: RecordedConsolidation, state: ConsolidatedTestResultState, runs: Map[RunKey, DerivedRun])

private[state] object DerivedState {

  def of(recorded: RecordedConsolidation, earlierRuns: Map[RunKey, DerivedRun]): DerivedState = {
    val modules = recorded.modules.values.toVector.sortBy(_.name.value).map { module =>
      module -> derivedRunsOf(module, recorded.isEnded, earlierRuns)
    }
    val moduleResultStates = modules.map { (module, runs) =>
      ModuleResultState(
        module.duration,
        module.attachments,
        module.name,
        runs.map(_._2.state),
        module.testClassesNotRunInNameOrder,
        module.isEndedAsNotRun,
        module.noTestsMatched,
        consolidationEndedFirst = recorded.isEnded && !module.isEnded
      )
    }
    DerivedState(
      recorded,
      ConsolidatedTestResultState(recorded.duration, recorded.attachments, recorded.buildTool, recorded.selectors, moduleResultStates),
      modules.flatMap(_._2).toMap
    )
  }

  private def derivedRunsOf(module: RecordedModule, consolidationEnded: Boolean, earlierRuns: Map[RunKey, DerivedRun]): Vector[(RunKey, DerivedRun)] = {
    val parentEnded = consolidationEnded || module.isEnded
    val inNumberingOrder = module.runs.zipWithIndex.sortBy(_._1)(RecordedRun.numberingOrder)
    inNumberingOrder.zipWithIndex.map { case ((run, index), position) =>
      val key = RunKey(module.name, index)
      key -> derivedRun(run, run.status(parentEnded), RunNumber(position + 1), earlierRuns.get(key))
    }
  }

  private def derivedRun(run: RecordedRun, status: RunStatus, number: RunNumber, earlier: Option[DerivedRun]): DerivedRun =
    earlier.filter(derived => (derived.recorded eq run) && derived.status == status) match {
      case Some(reused) if reused.state.number == number => reused
      case Some(reused)                                  => reused.copy(state = reused.state.copy(number = number))
      case None                                          => DerivedRun(run, status, run.state(number, status))
    }
}
