package org.scalatest.mill

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import scala.concurrent.duration.*

/**
 * Holds a module's tests open: the body calls `start`, which returns once the test releases it. Every wait is bounded, so
 * a condition that never holds fails the test rather than hanging it.
 */
private[mill] final class HeldModuleBody {

  private val started = new CountDownLatch(1)
  private val released = new CountDownLatch(1)

  /** Called by the module's body: records that it started, then waits for its release. */
  def start(): Unit = {
    started.countDown()
    HeldModuleBody.await(released, "the held module's tests were never released")
  }

  def awaitStart(): Unit = HeldModuleBody.await(started, "the held module's tests never started")

  def release(): Unit = released.countDown()
}

private[mill] object HeldModuleBody {

  val timeout: FiniteDuration = 10.seconds

  private def await(latch: CountDownLatch, never: String): Unit =
    if (!latch.await(timeout.toMillis, TimeUnit.MILLISECONDS))
      throw new IllegalStateException(never)

  /** Waits until `condition` holds, and gives whether it held within the timeout. */
  def awaitCondition(condition: => Boolean): Boolean = {
    val deadline = timeout.fromNow
    while (!condition && deadline.hasTimeLeft())
      Thread.sleep(1)
    condition
  }

  /** Starts a daemon thread that does what `body` does, so that a thread left waiting never keeps the test JVM running. */
  def startThread(name: String)(body: => Unit): Thread = {
    val thread = new Thread(() => body, name)
    thread.setDaemon(true)
    thread.start()
    thread
  }

  def isParked(thread: Thread): Boolean = Set(Thread.State.WAITING, Thread.State.TIMED_WAITING).contains(thread.getState)
}
