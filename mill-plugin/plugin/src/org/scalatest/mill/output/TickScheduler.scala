package org.scalatest.mill.output

import scala.concurrent.duration.FiniteDuration

/** The time that progress output follows. A change to the system's time does not move it. */
private[mill] trait TickScheduler {

  /** The time since a fixed moment. */
  def now: FiniteDuration

  /**
   * Runs `tick` once `firstGap` has passed, and never before this call returns. Each tick returns the gap between its own
   * end and the next tick, or `None` if it is the last one.
   */
  def start(firstGap: FiniteDuration)(tick: () => Option[FiniteDuration]): Ticks
}

private[mill] trait Ticks {

  /** Does not wait for a tick that has started, which can therefore still be running when this returns. */
  def stop(): Unit
}
