package org.scalatest.mill

/**
 * Starts each module run of one evaluation of `scalatest/test` until the evaluation closes the gate, then refuses every
 * later module run. Each module run's state moves under the gate's lock. A module run therefore starts only while the
 * gate is open, and the evaluation can wait for every started module run to end.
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

  /** Runs `recordEnd` under the gate's lock, and wakes the wait of the evaluation of `scalatest/test`. */
  def end(recordEnd: () => Unit): Unit =
    synchronized {
      recordEnd()
      notifyAll()
    }

  /** Parks the calling thread until none of the module runs is running. */
  def awaitEnd(moduleRuns: Seq[ModuleRun[?]]): Unit =
    synchronized {
      while (moduleRuns.exists(_.isRunning))
        wait()
    }
}
