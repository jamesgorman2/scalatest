package org.scalatest.mill.output

import java.util.concurrent.{ScheduledThreadPoolExecutor, TimeUnit}
import scala.concurrent.duration.{DurationLong, FiniteDuration}

/** Runs ticks on a daemon thread, by the JVM's monotonic clock. */
private[mill] final class MonotonicTickScheduler extends TickScheduler {

  // The value of `System.nanoTime` can be close to its limits, so only its differences are safe to use.
  private val startedAt: Long = System.nanoTime()

  def now: FiniteDuration = (System.nanoTime() - startedAt).nanos

  def start(firstGap: FiniteDuration)(tick: () => Option[FiniteDuration]): () => Unit = {
    val executor = new ScheduledThreadPoolExecutor(1, daemonThread)
    executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false)

    // If the ticks stop while a tick runs, this throws at the end of that tick, and the executor drops the exception.
    def schedule(gap: FiniteDuration): Unit =
      executor.schedule((() => tick().foreach(schedule)): Runnable, gap.toNanos, TimeUnit.NANOSECONDS)

    schedule(firstGap)
    () => executor.shutdown()
  }

  private def daemonThread(body: Runnable): Thread = {
    val thread = new Thread(body, "scalatest/test progress output")
    thread.setDaemon(true)
    thread
  }
}
