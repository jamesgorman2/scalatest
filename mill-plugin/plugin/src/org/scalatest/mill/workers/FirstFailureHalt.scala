package org.scalatest.mill.workers

import org.scalatest.mill.arguments.HaltOnFailure

import java.util.concurrent.atomic.AtomicBoolean
import scala.util.control.NonFatal

/**
 * Halt `scalatest/test` at its first failure. Every module of one `scalatest/test` shares one of these, and any thread
 * can call it.
 *
 * @param haltOnFailure if false, `scalatest/test` never halts
 * @param drainQueues   keep the waiting test classes of every module from starting
 * @param onDrainError  take what `drainQueues` threw. `scalatest/test` has still halted.
 */
private[mill] final class FirstFailureHalt(
  haltOnFailure: HaltOnFailure,
  drainQueues:   () => Unit,
  onDrainError:  Throwable => Unit,
) {

  private val halted: AtomicBoolean = new AtomicBoolean(false)

  def hasHalted: Boolean = halted.get

  /** If false, a further failure changes nothing, so the caller need not look for one. */
  def haltsAtNextFailure: Boolean = haltOnFailure && !hasHalted

  /** Halt because of a failure. Only the first call acts. */
  def halt(): Unit =
    // The flag must be set before the drain. A module reads the flag again once it has laid out its queues, so a module
    // that lays them out too late for the drain to find them starts no worker.
    if (haltOnFailure && halted.compareAndSet(false, true)) {
      try {
        drainQueues()
      } catch {
        case NonFatal(thrown) => onDrainError(thrown)
      }
    }
}
