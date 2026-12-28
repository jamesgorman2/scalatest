package org.scalatest.mill

import org.scalatest.mill.workers.HaltOnFirstFailure

/** The `HaltOnFirstFailure` of a test that does not drain Mill's queues. */
private[mill] object SampleHalt {

  /** @param onHalt called as `scalatest/test` halts, in place of the drain of the queues */
  def atFirstFailure(onHalt: () => Unit = () => ()): HaltOnFirstFailure = new HaltOnFirstFailure(haltOnFailure = true, drainQueues = onHalt, onDrainError = throw _)

  def never: HaltOnFirstFailure = new HaltOnFirstFailure(haltOnFailure = false, drainQueues = () => (), onDrainError = throw _)

  def alreadyHalted: HaltOnFirstFailure = {
    val haltOnFirstFailure = atFirstFailure()
    haltOnFirstFailure.halt()
    haltOnFirstFailure
  }
}
