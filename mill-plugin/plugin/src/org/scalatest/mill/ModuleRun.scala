package org.scalatest.mill

import java.util.concurrent.atomic.AtomicReference

/**
 * One module's run of its tests, which the build enters once, from any thread, with the body that runs those tests.
 *
 * @param module the module whose tests the body runs
 */
private[mill] final class ModuleRun[M](val module: RunnableModule[M]) {

  private val currentState = new AtomicReference[ModuleRun.State](ModuleRun.State.NotEntered)

  def state: ModuleRun.State = currentState.get

  /** Runs the body, records its end and anything it throws, then rethrows what it threw. */
  def enter(body: => Unit): Unit = {
    if (!currentState.compareAndSet(ModuleRun.State.NotEntered, ModuleRun.State.Running))
      throw new IllegalStateException(s"the module run of ${module.name.value} was entered more than once")
    try {
      body
      currentState.set(ModuleRun.State.Ended(None))
    } catch {
      case thrown: Throwable =>
        currentState.set(ModuleRun.State.Ended(Some(thrown)))
        throw thrown
    }
  }
}

private[mill] object ModuleRun {

  enum State {
    case NotEntered
    case Running
    case Ended(thrown: Option[Throwable])
  }
}
