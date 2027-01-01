package org.scalatest.mill.output

import scala.concurrent.duration.FiniteDuration

/** The time that progress output follows. A change to the system's time does not move it. */
private[mill] trait TickScheduler {

  /** The time since a fixed moment. */
  def now: FiniteDuration

  /**
   * Starts ticks that run one at a time, the first once `firstGap` has passed. This call does not run a tick itself, but
   * another thread can run one before this call returns.
   *
   * @param tick returns the gap between its own end and the next tick, or `None` if it is the last one
   * @return stops the ticks. It does not wait for a tick that has started, which can therefore still be running when it
   *         returns.
   */
  def start(firstGap: FiniteDuration)(tick: () => Option[FiniteDuration]): () => Unit
}
