package org.scalatest.mill.output

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.scalatest.concurrent.Eventually
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.time.Seconds
import org.scalatest.time.Span
import scala.concurrent.duration.DurationInt

final class MonotonicTickSchedulerSpec extends AnyFreeSpec with should.Matchers with Eventually {

  "The ticks of the JVM's monotonic clock run on a daemon thread, which ends when they stop, even if the next tick is not due" in {
    val tickThreads = new LinkedBlockingQueue[Thread]
    val stopTicks = new MonotonicTickScheduler().start(firstGap = 1.milli) { () =>
      tickThreads.add(Thread.currentThread)
      Some(1.hour)
    }
    val thread = Option(tickThreads.poll(10, TimeUnit.SECONDS)).getOrElse(fail("no tick ran in 10 seconds"))
    // After a tick, its thread waits with a time limit only once the next tick is scheduled.
    eventually(timeout(Span(10, Seconds)))(thread.getState shouldBe Thread.State.TIMED_WAITING)
    stopTicks()

    thread.isDaemon shouldBe true
    thread.join(10.seconds.toMillis)
    thread.isAlive shouldBe false
  }
}
