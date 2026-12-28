package org.scalatest.mill

import org.scalatest.mill.workers.HaltOnFirstFailure

/** Creates a `HaltOnFirstFailure` for a test that does not drain Mill's queues. */
private[mill] object SampleHaltOnFirstFailure {

  /** @param onHalt called when `scalatest/test` halts, instead of draining the queues */
  def enabled(onHalt: () => Unit = () => ()): HaltOnFirstFailure = new HaltOnFirstFailure(haltOnFailure = true, drainQueues = onHalt, onDrainError = throw _)

  def disabled: HaltOnFirstFailure = new HaltOnFirstFailure(haltOnFailure = false, drainQueues = () => (), onDrainError = throw _)

  def alreadyHalted: HaltOnFirstFailure = {
    val haltOnFirstFailure = enabled()
    haltOnFirstFailure.halt()
    haltOnFirstFailure
  }
}
