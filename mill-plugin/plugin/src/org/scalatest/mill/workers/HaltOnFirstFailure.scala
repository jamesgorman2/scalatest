package org.scalatest.mill.workers

import org.scalatest.mill.arguments.HaltOnFailure

import java.util.concurrent.atomic.AtomicBoolean
import scala.util.control.NonFatal

/**
 * Halts `scalatest/test` at its first failure. All the modules of one `scalatest/test` share one instance, which is
 * thread-safe.
 *
 * @param haltOnFailure if false, `scalatest/test` never halts
 * @param drainQueues   stops the waiting test classes of every module from starting
 * @param onDrainError  receives an error that `drainQueues` throws. `scalatest/test` still halts.
 */
private[mill] final class HaltOnFirstFailure(
  haltOnFailure: HaltOnFailure,
  drainQueues:   () => Unit,
  onDrainError:  Throwable => Unit,
) {

  private val halted: AtomicBoolean = new AtomicBoolean(false)

  def hasHalted: Boolean = halted.get

  /** If false, the next failure has no effect, so the caller does not need to look for one. */
  def shouldHaltOnNextFailure: Boolean = haltOnFailure && !hasHalted

  /** Only the first call has an effect. */
  def halt(): Unit =
    // Set the flag before draining the queues. A module checks the flag after it creates its queues. If it creates them
    // too late to be drained, it therefore still does not start a worker.
    if (haltOnFailure && halted.compareAndSet(false, true)) {
      try {
        drainQueues()
      } catch {
        case NonFatal(thrown) => onDrainError(thrown)
      }
    }
}
