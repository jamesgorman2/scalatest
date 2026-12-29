package org.scalatest.mill.workers

import org.scalatest.mill.arguments.HaltOnFailure

import java.util.concurrent.atomic.AtomicBoolean
import scala.util.control.NonFatal

/** All the modules of one `scalatest/test` share one instance, which is thread-safe. */
private[mill] final class HaltOnFirstFailure(
  haltOnFailure: HaltOnFailure,
  drainQueues:   () => Unit,
  onDrainError:  Throwable => Unit,
) {

  private val halted: AtomicBoolean = new AtomicBoolean(false)

  def hasHalted: Boolean = halted.get

  def shouldHaltOnNextFailure: Boolean = haltOnFailure && !hasHalted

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
