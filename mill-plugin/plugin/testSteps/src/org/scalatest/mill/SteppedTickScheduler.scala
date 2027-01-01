package org.scalatest.mill

import org.scalatest.mill.output.TickScheduler
import scala.annotation.tailrec
import scala.concurrent.duration.Duration
import scala.concurrent.duration.FiniteDuration

/** Time that only the test moves. Each tick runs on the test's own thread, so it never overlaps a step of the test. */
private[mill] final class SteppedTickScheduler extends TickScheduler {

  import SteppedTickScheduler.Tick

  private var currentTime: FiniteDuration = Duration.Zero

  private var latestTick: Option[Tick] = None

  private var nextTickAt: Option[FiniteDuration] = None

  private var errorOnNextRead: Option[Throwable] = None

  def now: FiniteDuration =
    synchronized {
      val error = errorOnNextRead
      errorOnNextRead = None
      error.foreach(throw _)
      currentTime
    }

  def start(firstGap: FiniteDuration)(tick: Tick): () => Unit =
    synchronized {
      latestTick = Some(tick)
      nextTickAt = Some(currentTime + firstGap)
      () => synchronized { nextTickAt = None }
    }

  def isTicking: Boolean = synchronized(nextTickAt.nonEmpty)

  /** Moves the time forward, and runs each tick that falls due, including one due at the end of `duration`. */
  def advance(duration: FiniteDuration): Unit = advanceTo(synchronized(currentTime) + duration)

  /** Moves the time forward without running a tick, as while a look takes time. */
  def spend(duration: FiniteDuration): Unit = synchronized { currentTime += duration }

  /** Runs a tick after the ticks have stopped, as when a tick was waiting for a lock while another thread stopped them. */
  def runTickThatWasWaiting(): Unit = {
    require(!isTicking, "the ticks have not stopped")
    synchronized(latestTick).foreach(_())
  }

  def throwOnNextRead(error: Throwable): Unit = synchronized { errorOnNextRead = Some(error) }

  @tailrec
  private def advanceTo(end: FiniteDuration): Unit =
    synchronized(nextTickAt).filter(_ <= end) match {
      case Some(dueAt) =>
        synchronized { currentTime = currentTime.max(dueAt) }
        val gap = synchronized(latestTick).flatMap(_())
        // The ticks can have stopped during this one.
        synchronized { if (isTicking) nextTickAt = gap.map(currentTime + _) }
        advanceTo(end)
      case None =>
        synchronized { currentTime = currentTime.max(end) }
    }
}

private[mill] object SteppedTickScheduler {

  type Tick = () => Option[FiniteDuration]
}
