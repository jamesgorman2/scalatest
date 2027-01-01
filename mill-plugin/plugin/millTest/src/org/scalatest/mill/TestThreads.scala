package org.scalatest.mill

import scala.concurrent.duration.DurationInt

object TestThreads {

  /** Waits until a lock blocks `thread`, the thread ends or `orUntil` is true. Throws an error after 10 seconds. */
  def awaitBlockedOrEnded(thread: Thread, orUntil: => Boolean = false): Unit = {
    val deadline = 10.seconds.fromNow
    while (!isBlockedOrEnded(thread) && !orUntil) {
      if (deadline.isOverdue()) throw new IllegalStateException(s"the thread ${ thread.getName } was neither blocked nor ended in time")
      Thread.onSpinWait()
    }
  }

  private def isBlockedOrEnded(thread: Thread): Boolean = {
    val state = thread.getState
    state == Thread.State.BLOCKED || state == Thread.State.TERMINATED
  }
}
