package org.scalatest.mill

import org.scalatest.mill.workers.FirstFailureHalt

/** The `FirstFailureHalt` of a test that does not drain Mill's queues. */
private[mill] object SampleHalt {

  /** @param onHalt called as `scalatest/test` halts, in place of the drain of the queues */
  def atFirstFailure(onHalt: () => Unit = () => ()): FirstFailureHalt = new FirstFailureHalt(haltOnFailure = true, drainQueues = onHalt, onDrainError = throw _)

  def never: FirstFailureHalt = new FirstFailureHalt(haltOnFailure = false, drainQueues = () => (), onDrainError = throw _)

  def alreadyHalted: FirstFailureHalt = {
    val firstFailureHalt = atFirstFailure()
    firstFailureHalt.halt()
    firstFailureHalt
  }
}
