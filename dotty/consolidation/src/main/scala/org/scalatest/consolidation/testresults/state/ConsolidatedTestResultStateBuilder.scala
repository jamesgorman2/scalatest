package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.{ CapturedIO, ModuleName, ModuleSelector }

import java.time.Instant

trait AddIO {
  def add(line: CapturedIO): Unit
}

/** Records one consolidation. Threads can share it, and the module and run builders it gives, without synchronizing. */
trait ConsolidatedTestResultStateBuilder extends AddIO {

  /**
   * The current state. Builds the suites of each open run to which an event was added since the last read. A write on
   * another thread waits for a read, and a read waits for a write.
   */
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
   * Records the consolidation's end time.
   *
   * @throws java.lang.IllegalStateException if the consolidation has already ended
   */
  def end(): Unit
}

object ConsolidatedTestResultStateBuilder {

  /** @param now the clock from which the consolidation reads every time it records */
  def start(buildTool: BuildTool, now: () => Instant): ConsolidatedTestResultStateBuilder = new Impl(buildTool, now)

  final class Impl private[state] (buildTool: BuildTool, now: () => Instant) extends ConsolidatedTestResultStateBuilder {

    // This object's lock guards the fields of this builder and of every module and run builder below it.
    private var root = ConsolidatedTestResultState(TimeRange.startingAt(now()), Attachments.none, buildTool, Vector.empty, modules = Vector.empty)
    private var modules = Map.empty[ModuleName, ModuleResultStateBuilder.Impl]
    private var lastState = Option.empty[ConsolidatedTestResultState]

    def state: ConsolidatedTestResultState =
      synchronized {
        val current = lastState.getOrElse(root.copy(modules = modules.values.toVector.sortBy(_.name.value).map(_.state)))
        lastState = Some(current)
        current
      }

    def add(selector: ModuleSelector): Unit = write { root = root.copy(selectors = root.selectors :+ selector) }

    def module(name: ModuleName): ModuleResultStateBuilder =
      synchronized {
        if (!modules.contains(name)) write { modules = modules.updated(name, new ModuleResultStateBuilder.Impl(name, now, write)) }
        modules(name)
      }

    def add(line: CapturedIO): Unit = write { root = root.copy(attachments = root.attachments.withOutput(line)) }

    def addToModuleOrRoot(name: ModuleName, line: CapturedIO): Unit =
      synchronized {
        if (modules.get(name).exists(_.isEnded))
          add(line)
        else
          module(name).add(line)
      }

    def addFailure(message: String): Unit = write { root = root.copy(attachments = root.attachments.withFailure(message)) }

    def end(): Unit =
      write {
        val ended = root.copy(duration = root.duration.end(now()))
        RunResultStateBuilder.closeAsNotEnded(modules.values.toVector.flatMap(_.openRuns))
        modules.values.foreach(_.consolidationEnded())
        root = ended
      }

    /** A change that throws must not have assigned anything. */
    private def write(change: => Unit): Unit =
      synchronized {
        if (root.complete) {
          throw new IllegalStateException("the consolidation has ended")
        }
        change
        lastState = None
      }
  }
}
