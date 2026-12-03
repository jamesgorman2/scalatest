package org.scalatest.mill

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import scala.concurrent.duration.*

/**
 * Threads that a test starts, and its waits on them. Every wait is bounded, so a condition that never holds fails the
 * test rather than hanging it.
 */
private[mill] object TestThreads {

  val timeout: FiniteDuration = 10.seconds

  def await(latch: CountDownLatch, timeoutMessage: String): Unit =
    if (!latch.await(timeout.toMillis, TimeUnit.MILLISECONDS))
      throw new IllegalStateException(timeoutMessage)

  /** Waits until `condition` holds, and gives whether it held within the timeout. */
  def awaitCondition(condition: => Boolean): Boolean = {
    val deadline = timeout.fromNow
    while (!condition && deadline.hasTimeLeft())
      Thread.sleep(1)
    condition
  }

  /** Starts a daemon thread that does what `body` does, so that a thread left waiting never keeps the test JVM running. */
  def start(name: String)(body: => Unit): Thread = {
    val thread = new Thread(() => body, name)
    thread.setDaemon(true)
    thread.start()
    thread
  }

  def isParked(thread: Thread): Boolean = Set(Thread.State.WAITING, Thread.State.TIMED_WAITING).contains(thread.getState)
}
