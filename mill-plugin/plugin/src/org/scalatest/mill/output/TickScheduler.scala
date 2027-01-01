package org.scalatest.mill.output

import scala.concurrent.duration.FiniteDuration

/**
 * Gives progress output the time, and runs its ticks. A tick is one call of the function that `start` takes. A change to
 * the system clock affects neither.
 */
private[mill] trait TickScheduler {

  /** The time since a fixed moment. */
  def now: FiniteDuration

  /**
   * Starts ticks that run one at a time, the first once `firstGap` has passed. This call does not run a tick itself, but
   * another thread can run one before this call returns.
   *
   * @param tick returns the gap between its own end and the next tick, or `None` if it is the last one
   * @return a function that stops the ticks, without waiting for a tick that has started
   */
  def start(firstGap: FiniteDuration)(tick: () => Option[FiniteDuration]): () => Unit
}
