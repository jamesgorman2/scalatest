package org.scalatest.mill

import scala.collection.mutable
import scala.concurrent.duration.Deadline
import scala.concurrent.duration.DurationInt
import scala.concurrent.duration.FiniteDuration

/**
 * The threads of an in-memory build, which a test moves on one step at a time. A thread is at rest once it has ended, or
 * while the condition that it waits for is false. The test changes what a thread waits for, then waits until every thread
 * is at rest again, so what each step does is over before the next step begins.
 *
 * Read and change what the threads and the test share only inside `locked`. What is passed to `waitUntil` or `awaitRest`
 * is evaluated under the same lock.
 *
 * @param timeLimit how long the threads may take to come to rest, which only a defect exceeds
 */
private[mill] final class SteppedThreads(timeLimit: FiniteDuration = 30.seconds) {

  // For each thread that has not ended, whether it is going on, which is the opposite of at rest. A waiting thread counts
  // as going on once its condition is true.
  private val isGoingOn = mutable.Map.empty[Thread, () => Boolean]

  private var escaped: Vector[Throwable] = Vector.empty

  /** @param onEnd called inside `locked` once the thread is over, and what escaped it is recorded */
  def start(name: String, onEnd: => Unit = ())(body: => Unit): Unit = {
    val thread = new Thread(() => runToEnd(body, onEnd), name)
    thread.setDaemon(true)
    locked { isGoingOn(thread) = () => true }
    thread.start()
  }

  def haveEnded: Boolean = locked(isGoingOn.isEmpty)

  /** Read or change what the threads share. Every waiting thread then checks its condition again. */
  def locked[A](body: => A): A =
    synchronized {
      try {
        body
      } finally {
        notifyAll()
      }
    }

  /** Called on one of these threads: wait, at rest, until the condition is true. */
  def waitUntil(condition: => Boolean): Unit =
    synchronized {
      isGoingOn(Thread.currentThread) = () => condition
      notifyAll()
      try {
        while (!condition) wait()
      } finally {
        isGoingOn(Thread.currentThread) = () => true
      }
    }

  /**
   * Called on the test's thread: wait until every thread is at rest. Throw the first throwable, if any, that has escaped a
   * thread since the last call, with each later one as suppressed.
   *
   * @param alsoAwaited name what else the test waits for, or give `None` once that is over
   * @throws java.lang.IllegalStateException if the wait takes longer than the time limit
   */
  def awaitRest(alsoAwaited: => Option[String] = None): Unit =
    synchronized {
      notifyAll()
      val deadline = Deadline.now + timeLimit
      def awaited: Iterable[String] = isGoingOn.collect { case (thread, goesOn) if goesOn() => thread.getName } ++ alsoAwaited
      while (awaited.nonEmpty && !deadline.isOverdue()) wait(deadline.timeLeft.toMillis.max(1))
      val thrown = escaped ++
        Option.when(awaited.nonEmpty)(new IllegalStateException(s"the in-memory build did not come to rest: still waiting for ${ awaited.mkString(", ") }"))
      escaped = Vector.empty
      SteppedThreads.throwFirst(thrown)
    }

  private def runToEnd(body: => Unit, onEnd: => Unit): Unit =
    try {
      body
    } catch {
      case thrown: Throwable => locked { escaped :+= thrown }
    } finally {
      locked {
        isGoingOn -= Thread.currentThread
        onEnd
      }
    }
}

private[mill] object SteppedThreads {

  /** Throw the first of these, if any, with each later one as suppressed. */
  def throwFirst(thrown: Seq[Throwable]): Unit =
    thrown.headOption.foreach { first =>
      // A throwable refuses to suppress itself.
      thrown.filterNot(_ eq first).foreach(first.addSuppressed)
      throw first
    }
}
