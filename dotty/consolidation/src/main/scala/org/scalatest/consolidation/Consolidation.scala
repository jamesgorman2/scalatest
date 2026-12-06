package org.scalatest.consolidation

import java.time.Instant
import scala.collection.mutable
import org.scalatest.ScalaTestVersions
import org.scalatest.events.TestClassName

/**
 * Records the runs of one test command into one consolidated tree.
 *
 * Every method is thread-safe.
 */
final class Consolidation private[consolidation](
  moduleSelectors: Seq[ModuleSelector],
  buildTool:       BuildTool,
  now:             () => Instant,
  newRun:          (ModuleName, Option[Worker]) => RunAssembly
) {

  @volatile private var currentState: ConsolidationState = ConsolidationState.Open
  private var rootTimes: TimeRange = TimeRange.startingAt(now())
  private val runs = mutable.ArrayBuffer.empty[RunFeed]
  private val moduleTimes = mutable.Map.empty[ModuleName, TimeRange]
  private var rootAttachments = Attachments.none
  private val moduleAttachments = mutable.Map.empty[ModuleName, Attachments]
  private val modulesWithTestResult = mutable.Set.empty[ModuleName]
  private val modulesEndedAbnormally = mutable.Set.empty[ModuleName]
  private val failedModules = mutable.Set.empty[ModuleName]

  /**
   * The consolidation state, read without waiting for the consolidation's lock. It becomes failed, and stays failed,
   * once any node has failed (see [[ConsolidatedRoot#failed]]):
   *   - as soon as a run's event stream reports a suite, scope or test as failed, canceled or aborted, or the run itself
   *     as aborted or stopped, before the run's event stream ends;
   *   - as soon as a failure is attached to a module or to the root; and
   *   - for a node whose outcome is decided only once its run's event stream has ended, such as a test that has not run,
   *     once it has ended, or once the run's test worker has ended without writing its result (see
   *     [[RunFeed#workerEnded]]).
   *
   * While a run's event stream has not ended, a suite, scope or test that has not run, or that has no closing event,
   * does not fail the state.
   */
  def state: ConsolidationState = currentState

  /**
   * True when the event stream of one of the module's runs has reported a test as succeeded, failed, ignored, pending
   * or canceled, or a suite as aborted.
   *
   * A suite or test that the consolidation aborts for having no closing event is not a test result.
   */
  def hasTestResult(module: ModuleName): Boolean =
    synchronized {
      modulesWithTestResult.contains(module)
    }

  /**
   * True when any of the following holds:
   *   - a failure is attached to the module, as when a process of the module ended before any run existed in it (see
   *     [[addProcessEndedBeforeAnyRun]]);
   *   - one of the module's runs reported that it aborted or stopped; or
   *   - one of the module's runs is aborted with reason process failed, because, once its event stream has ended:
   *     - the event stream did not record how the run ended;
   *     - the run reported that it completed, and its test worker then ended without writing its result for the build
   *       tool (see [[RunFeed#workerEnded]]); or
   *     - the run reported that it completed while a suite, scope or test that ran in it has no closing event. A
   *       pseudo-suite, a suite that was never opened, or a node below a suite that reported that it aborted does not
   *       count.
   *
   * A failed or canceled test, a suite that reported that it aborted, and a node with the outcome not run in a completed
   * run do not end the module abnormally, although each fails the module (see [[modulesFailingTheTestCommand]]).
   */
  def hasEndedAbnormally(module: ModuleName): Boolean =
    synchronized {
      modulesEndedAbnormally.contains(module)
    }

  /**
   * The modules whose node has failed (see [[ConsolidatedModule#failed]]), ordered by name. A module is returned from the
   * moment its failure fails the consolidation state (see [[state]]). A failure attached to the root returns no module.
   */
  def modulesFailingTheTestCommand: Vector[ModuleName] =
    synchronized {
      failedModules.toVector.sortBy(_.value)
    }

  /**
   * Adds a run and passes its feed to `feedEventStream`. The run's event stream ends when `feedEventStream` returns or
   * throws.
   *
   * A module's runs are numbered from 1 by fork group, then by worker index. Runs without a worker come first, and
   * runs that tie keep the order in which they were added. The numbers are assigned each time the root is built, so a
   * run added later can change the numbers of runs added before it. Both the run's line in the human-readable output
   * and its run node in the JSON output show its number.
   *
   * @param module the run's module. The run appears under this module's line in the human-readable output.
   * @param worker the worker the run ran in. The run node in the JSON output records the worker's fork group but not its index.
   *               Once the worker has ended, call the feed's [[RunFeed#workerEnded]] with whether it wrote its result.
   * @return the run, whose event stream has ended
   * @throws java.lang.IllegalStateException if the consolidation has ended, with the message `the consolidation has ended`
   */
  def addRun(module: ModuleName, worker: Option[Worker] = None)(feedEventStream: RunFeed => Unit): EndedRun = {
    val feed = synchronized {
      requireOpen()
      val added = new RunFeed(this, newRun(module, worker))
      runs += added
      added
    }
    try {
      feedEventStream(feed)
    } finally {
      feed.endEventStream()
    }
    new EndedRun(feed)
  }

  /**
   * Attaches to the module the failure `A process ended before any run existed in it`, as [[addModuleFailure]] does.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended, with the message `the consolidation has ended`
   */
  def addProcessEndedBeforeAnyRun(module: ModuleName): Unit = addModuleFailure(module, Consolidation.processEndedBeforeAnyRun)

  /**
   * Attaches to the module a line captured from a runner that is not a run, such as a build tool's discovery runner.
   * A module with output but no run still appears in the human-readable and JSON outputs. The module's captured lines
   * follow the lines for its runs, in the order in which they were attached.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended, with the message `the consolidation has ended`
   */
  def addModuleOutput(module: ModuleName, line: CapturedLine): Unit =
    synchronized {
      requireOpen()
      attachToModule(module, _.withOutput(line))
    }

  /**
   * Attaches to the module the message of a failure that belongs to none of its runs, such as its tests not starting.
   * The module then has the outcome `NodeOutcome.Aborted`, has failed, and has ended abnormally, and the consolidation
   * state is failed. A module with a failure but no run still appears in the human-readable and JSON outputs. The
   * module's failures follow its captured lines, in the order in which they were attached.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended, with the message `the consolidation has ended`
   */
  def addModuleFailure(module: ModuleName, message: String): Unit =
    synchronized {
      requireOpen()
      attachToModule(module, _.withFailure(message))
      endModuleAbnormally(module)
      recordWhetherFailed(module)
    }

  /**
   * Attaches to the root a line captured from a runner that is not a run, such as a build tool's discovery runner.
   * The root's captured lines follow the lines for every module, in the order in which they were attached.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended, with the message `the consolidation has ended`
   */
  def addRootOutput(line: CapturedLine): Unit =
    synchronized {
      requireOpen()
      rootAttachments = rootAttachments.withOutput(line)
    }

  /**
   * Attaches to the root the message of a failure that belongs to no module, run or test, such as an exception that
   * the build tool throws while it runs the modules' tests. The root then has the outcome `NodeOutcome.Aborted` and has
   * failed, and the consolidation state is failed. No module fails for it (see [[modulesFailingTheTestCommand]]). The
   * root's failures follow its captured lines, in the order in which they were attached.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended, with the message `the consolidation has ended`
   */
  def addRootFailure(message: String): Unit =
    synchronized {
      requireOpen()
      rootAttachments = rootAttachments.withFailure(message)
      if (root.failed) {
        fail()
      }
    }

  /**
   * Records the module's start time, read from the consolidation's clock. A module started again takes the later start
   * time and loses any end time it had. A module that is timed but has no run still appears in the human-readable and
   * JSON outputs.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended, with the message `the consolidation has ended`
   */
  def startModule(module: ModuleName): Unit =
    synchronized {
      requireOpen()
      moduleTimes(module) = TimeRange.startingAt(now())
    }

  /**
   * Records the module's end time, read from the consolidation's clock. A module ended again takes the later end time.
   * A module ended without being started has an end time but no start time. A module that is timed but has no run
   * still appears in the human-readable and JSON outputs.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended, with the message `the consolidation has ended`
   */
  def endModule(module: ModuleName): Unit =
    synchronized {
      requireOpen()
      moduleTimes(module) = moduleTimes.getOrElse(module, TimeRange.unmeasured).end(now())
    }

  /**
   * Ends the consolidation. Once it has ended, nothing more can be added to it.
   *
   * @return the ended consolidation, which holds its final state and writes its outputs
   * @throws java.lang.IllegalStateException if the consolidation has ended, with the message `the consolidation has ended`.
   *                                         Also if a run's event stream has not ended, as happens when this is called
   *                                         from within [[addRun]]'s `feedEventStream`. The message then names the
   *                                         run's module, such as `the event stream of a run under core.test has not
   *                                         ended`.
   */
  def end(): EndedConsolidation =
    synchronized {
      requireOpen()
      runs.foreach(_.requireEventStreamEnded())
      rootTimes = rootTimes.end(now())
      currentState = currentState.withEnd
      new EndedConsolidation(this, currentState)
    }

  private[consolidation] def write(writers: Seq[ConsolidatedWriter]): Unit =
    synchronized {
      val consolidated = root
      writers.foreach(_(consolidated))
    }

  /**
   * The root built from everything added so far, with each module that has a run or an attachment, or has started or
   * ended. Each call builds the root afresh. A run whose event stream has not ended is built from the events fed to it
   * so far. Until its event stream ends, no suite, scope or test in it is marked not run, or aborted for having no
   * closing event.
   */
  def root: ConsolidatedRoot =
    synchronized {
      val runsByModule = runs.toVector.map(_.assembled).groupBy(_.module)
      val modules = (runsByModule.keySet ++ moduleTimes.keySet ++ moduleAttachments.keySet).toVector
        .sortBy(_.value)
        .map(module => moduleNodeOf(module, runsByModule.getOrElse(module, Vector.empty)))
      new ConsolidatedRoot(buildTool, moduleSelectors, outcomeOf(rootAttachments), rootTimes, modules, rootAttachments)
    }

  private def moduleNodeOf(module: ModuleName, runsOfModule: Vector[AssembledRun]): ConsolidatedModule = {
    val attachments = moduleAttachments.getOrElse(module, Attachments.none)
    ConsolidatedModule.of(module, outcomeOf(attachments), moduleTimes.getOrElse(module, TimeRange.unmeasured), runsOfModule, attachments)
  }

  private def outcomeOf(attachments: Attachments): Option[NodeOutcome] = NodeOutcome.abortedWhere(attachments.failures.nonEmpty)

  private def attachToModule(module: ModuleName, attach: Attachments => Attachments): Unit =
    moduleAttachments(module) = attach(moduleAttachments.getOrElse(module, Attachments.none))

  private[consolidation] def feed(add: => Unit): Unit =
    synchronized {
      requireOpen()
      add
    }

  private def fail(): Unit = currentState = currentState.withFailure

  private[consolidation] def recordTestResult(module: ModuleName): Unit = {
    assertLockHeld()
    modulesWithTestResult += module
  }

  private[consolidation] def endModuleAbnormally(module: ModuleName): Unit = {
    assertLockHeld()
    modulesEndedAbnormally += module
  }

  /** Records that a node of the module has failed, which fails the module's node and the root. */
  private[consolidation] def recordFailed(module: ModuleName): Unit = {
    assertLockHeld()
    failedModules += module
    fail()
  }

  // Builds the trees of the module's runs, so a run calls it once its event stream has ended, not for each event.
  private[consolidation] def recordWhetherFailed(module: ModuleName): Unit = {
    assertLockHeld()
    if (moduleNodeOf(module, runs.toVector.filter(_.module == module).map(_.assembled)).failed) {
      recordFailed(module)
    }
  }

  private[consolidation] def assertLockHeld(): Unit = assert(Thread.holdsLock(this), "the consolidation's lock is not held")

  private def requireOpen(): Unit =
    if (currentState.ended) {
      throw new IllegalStateException("the consolidation has ended")
    }
}

object Consolidation {

  /** The version of `com.edc:scalatest-core_3` that this library was built with. The JSON output writes it as `scalaTestVersion`. */
  val scalaTestVersion: String = ScalaTestVersions.ScalaTestVersion

  private[consolidation] val processEndedBeforeAnyRun: String = "A process ended before any run existed in it"

  /**
   * Starts a consolidation, whose start time is `now`.
   *
   * @param moduleSelectors the module selectors, in the order given, each with the test modules it resolved to
   * @param buildTool       the build tool that started the runs
   * @param now             get the current Instant
   */
  def start(
    moduleSelectors: Seq[ModuleSelector],
    buildTool:       BuildTool,
    now:             () => Instant
  ): Consolidation =
    new Consolidation(
      moduleSelectors,
      buildTool,
      now,
      RunAssembly.apply
    )
}

/** Receives one run's event stream and captured lines, in the order in which they were read. */
final class RunFeed private[consolidation](consolidation: Consolidation, newRun: RunAssembly) {

  private val run = new GuardedByConsolidation(consolidation, newRun)
  private val endedEventStream = new GuardedByConsolidation(consolidation, Option.empty[AssembledEventStream])

  /**
   * Adds the next event of the run's event stream.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended, with the message `the consolidation has ended`.
   *                                         Also if the run's event stream has ended. The message then names the run's
   *                                         module, such as `the event stream of a run under core.test has ended`.
   */
  def add(event: RunEvent): Unit =
    consolidation.feed {
      if (endedEventStream.get.nonEmpty) {
        throw new IllegalStateException(s"the event stream of a run under ${ module.value } has ended")
      }
      val decoded = event.decoded
      run.set(run.get.added(decoded))
      // A run that ends abnormally may have lost some of its module's test results.
      if (RunAssembly.endsRunAbnormally(decoded)) {
        consolidation.endModuleAbnormally(module)
      }
      if (RunAssembly.carriesFailingOutcome(decoded)) {
        consolidation.recordFailed(module)
      }
      if (RunAssembly.reportsTestResult(decoded)) {
        consolidation.recordTestResult(module)
      }
    }

  /**
   * Adds the next line captured from the run's processes. Lines can still be added after the run's event stream has
   * ended.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended, with the message `the consolidation has ended`
   */
  def add(line: CapturedLine): Unit =
    consolidation.feed {
      run.set(run.get.added(line))
    }

  /**
   * Records whether the run's test worker wrote its result for the build tool. Call it once the worker has ended, before
   * or after the run's event stream ends. Calling it again with the same value changes nothing.
   *
   * A run that reported that it completed, and whose worker ended without writing its result, is aborted with reason
   * process failed once its event stream has ended. The run and its module have then failed, and its module has ended
   * abnormally. A run that reported that it aborted or stopped keeps that outcome. A run for which this is never called
   * keeps the outcome its event stream gives.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended, with the message `the consolidation has ended`.
   *                                         Also if it was already called with the other value. The message then
   *                                         names the run's module and how its worker first ended, such as
   *                                         `the worker of a run under core.test has already ended without writing its result`.
   */
  def workerEnded(wroteResult: Boolean): Unit =
    consolidation.feed {
      run.set(run.get.withWorkerEnd(WorkerEnd.from(wroteResult)))
      if (endedEventStream.get.nonEmpty) {
        endWith(run.get.assembledWholeEventStream)
      }
    }

  private[consolidation] def module: ModuleName = run.get.module

  private[consolidation] def endEventStream(): Unit =
    consolidation.feed {
      if (endedEventStream.get.isEmpty) {
        run.set(run.get.withEventStreamEnded)
        endWith(run.get.assembledWholeEventStream)
      }
    }

  private def endWith(eventStream: AssembledEventStream): Unit = {
    endedEventStream.set(Some(eventStream))
    // A run that aborted or stopped may have lost some of its module's test results.
    if (eventStream.endsItsModuleAbnormally) {
      consolidation.endModuleAbnormally(module)
    }
    consolidation.recordWhetherFailed(module)
  }

  private[consolidation] def addAssigned(classes: Iterable[TestClassName]): Unit =
    consolidation.feed {
      run.set(run.get.withAssigned(classes))
    }

  private[consolidation] def requireEventStreamEnded(): Unit =
    if (endedEventStream.get.isEmpty) {
      throw eventStreamNotEnded
    }

  private[consolidation] def assembled: AssembledRun = run.get.assembled(endedEventStream.get.getOrElse(run.get.assembledWholeEventStream))

  private def eventStreamNotEnded: IllegalStateException =
    new IllegalStateException(s"the event stream of a run under ${ module.value } has not ended")
}

/**
 * A consolidation that has ended.
 *
 * @param state the consolidation's final state
 */
final class EndedConsolidation private[consolidation](consolidation: Consolidation, val state: ConsolidationState) {

  /** Writes the consolidation to each writer, in the order given. Blocks every method of the consolidation except its `state`. */
  def write(writers: Seq[ConsolidatedWriter]): Unit = consolidation.write(writers)
}

/** A run whose event stream has ended. */
final class EndedRun private[consolidation](feed: RunFeed) {

  /**
   * Records the test classes that were assigned to the run. A run that was assigned test classes but ran none of them
   * still has a line in the human-readable output.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended, with the message `the consolidation has ended`
   */
  private[scalatest] def addAssignedTestClasses(classes: Iterable[TestClassName]): Unit = feed.addAssigned(classes)
}

private[consolidation] final class GuardedByConsolidation[A](consolidation: Consolidation, initial: A) {

  private var current = initial

  def get: A = {
    consolidation.assertLockHeld()
    current
  }

  def set(value: A): Unit = {
    consolidation.assertLockHeld()
    current = value
  }
}
