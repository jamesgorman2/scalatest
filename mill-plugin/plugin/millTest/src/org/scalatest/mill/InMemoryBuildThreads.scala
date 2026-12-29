package org.scalatest.mill

import scala.collection.mutable
import scala.concurrent.duration.Deadline
import scala.concurrent.duration.DurationInt
import scala.concurrent.duration.FiniteDuration

/**
 * The threads of an in-memory build, which the test controls one step at a time. A thread is idle after it has ended, or
 * while it waits for a condition that is false. In each step, the test makes a condition true, then waits until every
 * thread is idle again. All the effects of a step have therefore finished before the next step.
 *
 * Read and change the state that the threads and the test share only inside `locked`. The arguments of `waitUntil` and
 * `awaitIdle` are evaluated under the same lock.
 */
private[mill] final class InMemoryBuildThreads(timeLimit: FiniteDuration = 30.seconds) {

  // Contains each thread that has not ended. The function returns false while the thread is idle. A waiting thread becomes
  // active when its condition becomes true, even if the thread has not woken up yet.
  private val isActive = mutable.Map.empty[Thread, () => Boolean]

  private var uncaughtErrors: Vector[Throwable] = Vector.empty

  /** @param onEnd called inside `locked` after the thread has ended and its uncaught error, if any, is recorded */
  def start(name: String, onEnd: => Unit = ())(body: => Unit): Unit = {
    val thread = new Thread(() => runToEnd(body, onEnd), name)
    thread.setDaemon(true)
    locked { isActive(thread) = () => true }
    thread.start()
  }

  def haveEnded: Boolean = locked(isActive.isEmpty)

  def locked[A](body: => A): A =
    synchronized {
      try {
        body
      } finally {
        notifyAll()
      }
    }

  /** Call this only on one of these threads. */
  def waitUntil(condition: => Boolean): Unit =
    synchronized {
      isActive(Thread.currentThread) = () => condition
      notifyAll()
      try {
        while (!condition) wait()
      } finally {
        isActive(Thread.currentThread) = () => true
      }
    }

  /**
   * Call this only on the test's thread. If any thread has thrown an error since the last call, throws the first error,
   * with the later ones as suppressed exceptions.
   *
   * @param otherActivity the name of something else to wait for, or `None` after it has finished
   */
  def awaitIdle(otherActivity: => Option[String] = None): Unit =
    synchronized {
      notifyAll()
      val deadline = Deadline.now + timeLimit
      def activeNames: Iterable[String] = isActive.collect { case (thread, threadIsActive) if threadIsActive() => thread.getName } ++ otherActivity
      while (activeNames.nonEmpty && !deadline.isOverdue()) wait(deadline.timeLeft.toMillis.max(1))
      val errors = uncaughtErrors ++
        Option.when(activeNames.nonEmpty)(
          new IllegalStateException(s"the in-memory build did not become idle: still waiting for ${ activeNames.mkString(", ") }")
        )
      uncaughtErrors = Vector.empty
      InMemoryBuildThreads.throwFirst(errors)
    }

  private def runToEnd(body: => Unit, onEnd: => Unit): Unit =
    try {
      body
    } catch {
      case thrown: Throwable => locked { uncaughtErrors :+= thrown }
    } finally {
      locked {
        isActive -= Thread.currentThread
        onEnd
      }
    }
}

private[mill] object InMemoryBuildThreads {

  def throwFirst(errors: Seq[Throwable]): Unit =
    errors.headOption.foreach { first =>
      // A throwable cannot suppress itself.
      errors.filterNot(_ eq first).foreach(first.addSuppressed)
      throw first
    }
}
