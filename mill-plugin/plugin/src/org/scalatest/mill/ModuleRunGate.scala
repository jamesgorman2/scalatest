package org.scalatest.mill

/**
 * Starts each module run of one run of the test command until the test command closes it, and refuses every module run
 * after that. Each module run's state moves under the gate's lock, so a module run starts only while the gate is open,
 * and the test command can wait for every module run that the gate started to end.
 */
private[mill] final class ModuleRunGate {

  private var closed = false

  def close(): Unit = synchronized { closed = true }

  /** Where the gate is open, takes `start` under its lock and gives true; where it is closed, gives false. */
  private[mill] def startIfOpen(start: () => Unit): Boolean =
    synchronized {
      if (closed)
        false
      else {
        start()
        true
      }
    }

  /** Takes `end` under the gate's lock, and wakes the test command's wait. */
  private[mill] def end(end: () => Unit): Unit =
    synchronized {
      end()
      notifyAll()
    }

  /** Parks the calling thread until none of the module runs is running. */
  def awaitEnd(moduleRuns: Seq[ModuleRun[?]]): Unit =
    synchronized {
      while (moduleRuns.exists(_.state == ModuleRun.State.Running))
        wait()
    }
}
