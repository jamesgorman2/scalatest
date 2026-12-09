package org.scalatest.mill

import java.time.Instant
import java.util.concurrent.atomic.AtomicLong

/**
 * A clock whose every reading is one millisecond after the reading before it, so that two readings are never the
 * same.
 */
private[mill] final class TickingClock {

  private val millis = new AtomicLong(0)

  def now(): Instant = Instant.ofEpochMilli(millis.incrementAndGet())
}
