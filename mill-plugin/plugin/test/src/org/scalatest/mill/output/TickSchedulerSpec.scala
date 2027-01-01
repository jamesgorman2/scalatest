package org.scalatest.mill.output

import java.util.concurrent.ConcurrentLinkedQueue
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.SteppedTickScheduler
import scala.annotation.tailrec
import scala.concurrent.Await
import scala.concurrent.Promise
import scala.concurrent.duration.DurationInt
import scala.concurrent.duration.FiniteDuration
import scala.jdk.CollectionConverters.*

/** The rules that the real scheduler and the tests' stand-in for it both follow. */
final class TickSchedulerSpec extends AnyFreeSpec with should.Matchers {

  private sealed trait PassingTime {

    def scheduler: TickScheduler

    def passBetweenTicks(duration: FiniteDuration): Unit

    def passDuringTick(duration: FiniteDuration): Unit
  }

  private final class RealTime extends PassingTime {

    val scheduler: TickScheduler = new MonotonicTickScheduler

    def passBetweenTicks(duration: FiniteDuration): Unit = Thread.sleep(duration.toMillis)

    def passDuringTick(duration: FiniteDuration): Unit = Thread.sleep(duration.toMillis)
  }

  private final class SteppedTime extends PassingTime {

    val scheduler: SteppedTickScheduler = new SteppedTickScheduler

    def passBetweenTicks(duration: FiniteDuration): Unit = scheduler.advance(duration)

    def passDuringTick(duration: FiniteDuration): Unit = scheduler.spend(duration)
  }

  private final case class RecordedTick(startedAt: FiniteDuration, endedAt: FiniteDuration)

  private final class RecordedTicks(time: PassingTime) {

    private val recorded = new ConcurrentLinkedQueue[RecordedTick]

    def all: Seq[RecordedTick] = recorded.asScala.toSeq

    def start(firstGap: FiniteDuration)(tick: () => Option[FiniteDuration]): () => Unit =
      time.scheduler.start(firstGap) { () =>
        val startedAt = time.scheduler.now
        val gap = tick()
        recorded.add(RecordedTick(startedAt, endedAt = time.scheduler.now))
        gap
      }

    def await(count: Int): Unit = awaitUntil(time.scheduler.now + 10.seconds, count)

    @tailrec
    private def awaitUntil(deadline: FiniteDuration, count: Int): Unit =
      if (all.size < count) {
        if (time.scheduler.now > deadline) fail(s"${ all.size } of $count ticks ran in 10 seconds")
        time.passBetweenTicks(1.milli)
        awaitUntil(deadline, count)
      }
  }

  private val schedulers: Seq[(String, () => PassingTime)] = Seq(
    "The JVM's monotonic clock" -> (() => new RealTime),
    "Time that only the test moves" -> (() => new SteppedTime)
  )

  schedulers.foreach { (name, newTime) =>
    name - {
      "starts each tick once its gap has passed since the end of the tick before" in {
        val time = newTime()
        val ticks = new RecordedTicks(time)
        val startedAt = time.scheduler.now
        val stopTicks = ticks.start(firstGap = 20.millis) { () =>
          time.passDuringTick(10.millis)
          Some(30.millis)
        }
        ticks.await(3)
        stopTicks()

        val Seq(first, second, third) = ticks.all.take(3): @unchecked
        (first.startedAt - startedAt) should be >= 20.millis
        (second.startedAt - first.endedAt) should be >= 30.millis
        (third.startedAt - second.endedAt) should be >= 30.millis
      }

      "runs no tick after one that returns `None`" in {
        val time = newTime()
        val ticks = new RecordedTicks(time)
        val stopTicks = ticks.start(firstGap = 10.millis)(() => None)
        ticks.await(1)
        time.passBetweenTicks(100.millis)
        stopTicks()

        ticks.all should have size 1
      }

      "runs no tick after a stop during a tick" in {
        val time = newTime()
        val ticks = new RecordedTicks(time)
        val promisedStop = Promise[() => Unit]()
        promisedStop.success(ticks.start(firstGap = 10.millis) { () =>
          val stopTicks = Await.result(promisedStop.future, 10.seconds)
          stopTicks()
          Some(10.millis)
        })
        ticks.await(1)
        time.passBetweenTicks(100.millis)

        ticks.all should have size 1
      }
    }
  }

  // On the JVM's clock, the first tick could fall due before the test stops the ticks. `MonotonicTickSchedulerSpec`
  // shows that the real scheduler drops a tick that is not yet due.
  "Time that only the test moves runs no tick after a stop before the first tick is due" in {
    val time = new SteppedTime
    val ticks = new RecordedTicks(time)
    val stopTicks = ticks.start(firstGap = 20.millis)(() => Some(10.millis))
    stopTicks()
    time.passBetweenTicks(100.millis)

    ticks.all shouldBe empty
  }
}
