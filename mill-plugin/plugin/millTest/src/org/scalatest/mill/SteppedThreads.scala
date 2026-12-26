package org.scalatest.mill

import scala.collection.mutable
import scala.concurrent.duration.Deadline
import scala.concurrent.duration.DurationInt

/**
 * The threads of an in-memory build, which a test moves on one step at a time. A thread is at rest once it has ended, or
 * while it waits for a change that no other thread is going to make. The test makes such a change, then waits until every
 * thread is at rest again, so what each step does is over before the next step begins.
 *
 * What the threads and the test share is read and changed only inside `change`.
 */
private[mill] final class SteppedThreads {

  private var running: Int = 0

  private val awaited = mutable.Set.empty[() => Boolean]

  def start(name: String)(body: => Unit): Unit = {
    val thread = new Thread(
      () =>
        try {
          body
        } finally {
          change { running -= 1 }
        },
      name
    )
    thread.setDaemon(true)
    change { running += 1 }
    thread.start()
  }

  /** Read or change what the threads share. Every waiting thread then checks its condition again. */
  def change[A](body: => A): A =
    synchronized {
      try {
        body
      } finally {
        notifyAll()
      }
    }

  /** Wait on one of these threads, at rest, until the condition is true. */
  def waitUntil(condition: => Boolean): Unit =
    synchronized {
      val isTrue = () => condition
      awaited += isTrue
      running -= 1
      notifyAll()
      try {
        while (!isTrue()) wait()
      } finally {
        awaited -= isTrue
        running += 1
      }
    }

  /**
   * Wait on the test's thread until every thread is at rest and the condition is true.
   *
   * @throws java.lang.IllegalStateException if that takes 30 seconds, which only a defect does
   */
  def awaitRest(condition: => Boolean = true): Unit =
    synchronized {
      val deadline = Deadline.now + 30.seconds
      while (!(allAtRest && condition)) {
        if (deadline.isOverdue()) throw new IllegalStateException(s"the in-memory build did not come to rest: $running threads are running")
        wait(deadline.timeLeft.toMillis.max(1))
      }
    }

  // A waiting thread whose condition has become true is about to run.
  private def allAtRest: Boolean = running == 0 && !awaited.exists(isTrue => isTrue())
}
