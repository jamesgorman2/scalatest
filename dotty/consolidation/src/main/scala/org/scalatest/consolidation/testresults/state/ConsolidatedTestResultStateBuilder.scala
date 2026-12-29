package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.{ CapturedIO, ModuleName, ModuleSelector }

import java.time.Instant

trait AddIO {
  def add(line: CapturedIO): Unit
}

/**
 * Records the results of one consolidation. This builder is thread-safe, and so are the module and run builders that it
 * returns.
 */
trait ConsolidatedTestResultStateBuilder extends AddIO {

  /**
   * The current state. Reading it builds the suites of each open run that has received an event since the last read. A
   * read and a write never happen at the same time. Each waits for the other to finish.
   */
  def state: ConsolidatedTestResultState

  /** @throws java.lang.IllegalStateException if the consolidation has ended */
  def add(selector: ModuleSelector): Unit

  /**
   * Returns the builder of the named module. The first call for a name adds the module.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended and does not contain the module
   */
  def module(name: ModuleName): ModuleResultStateBuilder

  /**
   * Attaches a line of captured output to the root.
   *
   * @throws java.lang.IllegalStateException if the consolidation has ended
   */
  def add(line: CapturedIO): Unit

  /**
   * Attaches a line of captured output to the named module, or to the root if that module has ended. Adds the module if
   * it does not exist.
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
   * Ends the consolidation and records its end time. Each module or run that has not ended is then aborted.
   *
   * @throws java.lang.IllegalStateException if the consolidation has already ended
   */
  def end(): Unit
}

object ConsolidatedTestResultStateBuilder {

  /** @param now returns the current time, for the start and end times of the consolidation and its modules */
  def start(buildTool: BuildTool, now: () => Instant): ConsolidatedTestResultStateBuilder = new Impl(buildTool, now)

  final class Impl private[state] (buildTool: BuildTool, now: () => Instant) extends ConsolidatedTestResultStateBuilder {

    // This object's lock protects the fields of this builder and of all its module and run builders.
    private var root = ConsolidatedTestResultState(TimeRange.startingAt(now()), Attachments.none, buildTool, Vector.empty, modules = Vector.empty)
    private var modules = Map.empty[ModuleName, ModuleResultStateBuilder.Impl]
    private var lastState = Option.empty[ConsolidatedTestResultState]

    def state: ConsolidatedTestResultState =
      synchronized {
        val current = lastState.getOrElse(root.copy(modules = modules.values.toVector.sortBy(_.name.value).map(_.state)))
        lastState = Some(current)
        current
      }

    def add(selector: ModuleSelector): Unit = updateStateWith { root = root.copy(selectors = root.selectors :+ selector) }

    def module(name: ModuleName): ModuleResultStateBuilder =
      synchronized {
        if (!modules.contains(name))
          updateStateWith {
            modules = modules.updated(name, new ModuleResultStateBuilder.Impl(name, now, updateStateWith))
          }
        modules(name)
      }

    def add(line: CapturedIO): Unit = updateStateWith { root = root.copy(attachments = root.attachments.withOutput(line)) }

    def addToModuleOrRoot(name: ModuleName, line: CapturedIO): Unit =
      synchronized {
        if (modules.get(name).exists(_.isEnded))
          add(line)
        else
          module(name).add(line)
      }

    def addFailure(message: String): Unit = updateStateWith { root = root.copy(attachments = root.attachments.withFailure(message)) }

    def end(): Unit =
      updateStateWith {
        val ended = root.copy(duration = root.duration.end(now()))
        RunResultStateBuilder.closeAsNotEnded(modules.values.toVector.flatMap(_.openRuns))
        modules.values.foreach(_.markConsolidationEnded())
        root = ended
      }

    private def updateStateWith(change: => Unit): Unit =
      synchronized {
        if (root.complete) {
          throw new IllegalStateException("the consolidation has ended")
        }
        change
        lastState = None
      }
  }
}

private[state] type UpdateConsolidatedTestResultStateWith = (=> Unit) => Unit
