package org.scalatest.mill

/**
 * One module's run of its tests. The build calls `enter` once, from any thread, with the body that runs the tests.
 *
 * @param module the module whose tests the body runs
 * @param gate the gate of the evaluation of `scalatest/test`, which decides whether this module run starts
 */
private[mill] final class ModuleRun[M](val module: RunnableModule[M], gate: ModuleRunGate) {

  // Moves only under the gate's lock.
  @volatile private var currentState: ModuleRun.State = ModuleRun.State.NotEntered

  def state: ModuleRun.State = currentState

  def isNotEntered: Boolean = currentState == ModuleRun.State.NotEntered

  def isRunning: Boolean = currentState == ModuleRun.State.Running

  /**
   * Where the gate starts this module run, runs the body, records its end and anything it throws, then rethrows what it
   * threw. Where the gate refuses it, returns at once without running the body.
   */
  def enter(body: => Unit): Unit =
    if (gate.startIfOpen(() => startRunning())) {
      try {
        body
        gate.end(() => currentState = ModuleRun.State.Ended(None))
      } catch {
        case thrown: Throwable =>
          gate.end(() => currentState = ModuleRun.State.Ended(Some(thrown)))
          throw thrown
      }
    }

  private def startRunning(): Unit = {
    if (!isNotEntered)
      throw new IllegalStateException(s"the module run of ${module.name.value} was entered more than once")
    currentState = ModuleRun.State.Running
  }
}

private[mill] object ModuleRun {

  enum State {
    case NotEntered
    case Running
    case Ended(thrown: Option[Throwable])
  }
}
