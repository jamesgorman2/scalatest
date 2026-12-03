package org.scalatest.mill

/**
 * Starts each module run of one test command run until the test command closes the gate, then refuses every later module
 * run. Each module run's state moves under the gate's lock. A module run therefore starts only while the gate is open,
 * and the test command can wait for every started module run to end.
 */
private[mill] final class ModuleRunGate {

  private var closed = false

  def close(): Unit = synchronized { closed = true }

  /** Where the gate is open, runs `recordStart` under its lock and gives true; where it is closed, gives false. */
  def startIfOpen(recordStart: () => Unit): Boolean =
    synchronized {
      if (closed)
        false
      else {
        recordStart()
        true
      }
    }

  /** Runs `recordEnd` under the gate's lock, and wakes the test command's wait. */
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
