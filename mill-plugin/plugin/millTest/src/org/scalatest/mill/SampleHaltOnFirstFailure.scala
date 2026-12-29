package org.scalatest.mill

import org.scalatest.mill.workers.HaltOnFirstFailure

private[mill] object SampleHaltOnFirstFailure {

  def enabled(onHalt: () => Unit = () => ()): HaltOnFirstFailure = new HaltOnFirstFailure(haltOnFailure = true, drainQueues = onHalt, onDrainError = throw _)

  def disabled: HaltOnFirstFailure = new HaltOnFirstFailure(haltOnFailure = false, drainQueues = () => (), onDrainError = throw _)

  def alreadyHalted: HaltOnFirstFailure = {
    val haltOnFirstFailure = enabled()
    haltOnFirstFailure.halt()
    haltOnFirstFailure
  }
}
