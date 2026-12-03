package org.scalatest.mill

/**
 * Starts each module run of one run of the test command until the test command closes it, and refuses every module run
 * after that. Each module run's state moves under the gate's lock, so a module run starts only while the gate is open,
 * and the test command can wait for every module run that the gate started to end.
 */
private[mill] final class ModuleRunGate {

  private var closed = false

  def close(): Unit = synchronized { closed = true }

  /**
   * Called by `ModuleRun`. Where the gate is open, runs `recordStart` under its lock and gives true; where it is closed,
   * gives false.
   */
  def startIfOpen(recordStart: () => Unit): Boolean =
    synchronized {
      if (closed)
        false
      else {
        recordStart()
        true
      }
    }

  /** Called by `ModuleRun`. Runs `recordEnd` under the gate's lock, and wakes the test command's wait. */
  def end(recordEnd: () => Unit): Unit =
    synchronized {
      recordEnd()
      notifyAll()
    }

  /** Parks the calling thread until none of the module runs is running. */
  def awaitEnd(moduleRuns: Seq[ModuleRun[?]]): Unit =
    synchronized {
      while (moduleRuns.exists(_.state == ModuleRun.State.Running))
        wait()
    }
}
