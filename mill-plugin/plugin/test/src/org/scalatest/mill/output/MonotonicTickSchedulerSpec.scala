package org.scalatest.mill.output

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import scala.concurrent.duration.DurationInt
import scala.concurrent.duration.FiniteDuration

final class MonotonicTickSchedulerSpec extends AnyFreeSpec with should.Matchers {

  private final case class RecordedTick(thread: Thread, at: FiniteDuration)

  private final class RecordedTicks(firstGap: FiniteDuration, gap: FiniteDuration) {

    private val scheduler = new MonotonicTickScheduler

    private val recorded = new LinkedBlockingQueue[RecordedTick]

    val startedAt: FiniteDuration = scheduler.now

    private val ticks = scheduler.start(firstGap) { () =>
      recorded.add(RecordedTick(Thread.currentThread, scheduler.now))
      Some(gap)
    }

    def next(): RecordedTick = Option(recorded.poll(10, TimeUnit.SECONDS)).getOrElse(fail("no tick ran in 10 seconds"))

    def stop(): Unit = ticks.stop()
  }

  "The ticks of the JVM's monotonic clock" - {
    "each wait for their gap" in {
      val ticks = new RecordedTicks(firstGap = 20.millis, gap = 30.millis)
      val Seq(first, second, third) = Seq.fill(3)(ticks.next()): @unchecked
      ticks.stop()

      (first.at - ticks.startedAt) should be >= 20.millis
      (second.at - first.at) should be >= 30.millis
      (third.at - second.at) should be >= 30.millis
    }

    "run on a daemon thread, which ends when they stop, even if the next tick is not due" in {
      val ticks = new RecordedTicks(firstGap = 1.milli, gap = 1.hour)
      val thread = ticks.next().thread
      ticks.stop()

      thread.isDaemon shouldBe true
      thread.join(10.seconds.toMillis)
      thread.isAlive shouldBe false
    }
  }
}
