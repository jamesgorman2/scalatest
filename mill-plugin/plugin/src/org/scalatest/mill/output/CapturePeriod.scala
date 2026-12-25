package org.scalatest.mill.output

/**
 * The time during which output is captured. It must be over before the consolidation ends, because an ended consolidation
 * throws at whatever writes to it.
 *
 * `capture` and `end` are synchronized. Never call them from code that holds the consolidation's lock.
 */
final class CapturePeriod {

  private var over = false

  /** Run `write`, unless the period is over. The period cannot end while it runs. */
  def capture(write: => Unit): Unit =
    synchronized {
      if (!over) write
    }

  /** Wait for any write in progress, end the period, then run `lastWrites`. */
  def end(lastWrites: => Unit): Unit =
    synchronized {
      over = true
      lastWrites
    }
}
