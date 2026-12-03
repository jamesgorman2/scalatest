package org.scalatest.mill

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.scalatest.Assertions
import scala.concurrent.duration.*

/**
 * Holds a module's tests open: the body calls `holdUntilReleased`, which returns once the test releases them. Every wait is bounded by `TestThreads.timeout`.
 */
private[mill] final class HeldModuleBody {

  private val started = new CountDownLatch(1)
  private val released = new CountDownLatch(1)
  private val heldUntilReleased = new CountDownLatch(1)
  @volatile private var checkTimeout: FiniteDuration = Duration.Zero

  /** Called by the module's body: records that it started, then blocks until its release. */
  def holdUntilReleased(): Unit = {
    started.countDown()
    TestThreads.await(released, "the held module's tests were never released")
    heldUntilReleased.countDown()
  }

  def awaitStart(): Unit = TestThreads.await(started, "the held module's tests never started")

  def release(): Unit = released.countDown()

  /**
   * Releases the tests, on a thread of its own, once `condition` holds and `testCommand` is parked waiting for them to
   * end. `shouldHaveBeenHeldUntilReleased` does not wait, as its own wait would park the test command's thread.
   */
  def releaseWhenParked(testCommand: Thread, condition: => Boolean): Unit =
    startRelease(condition && TestThreads.isParked(testCommand), checkTimeout = Duration.Zero)

  /**
   * Releases the tests, on a thread of its own, once `condition` holds, which can be after the test command returns. The
   * check that they were held waits for the release.
   */
  def releaseWhen(condition: => Boolean): Unit = startRelease(condition, checkTimeout = TestThreads.timeout)

  private def startRelease(condition: => Boolean, checkTimeout: FiniteDuration): Unit = {
    this.checkTimeout = checkTimeout
    TestThreads.start("release of the held module's tests") {
      if (TestThreads.awaitCondition(condition))
        released.countDown()
    }
  }

  /**
   * Fails the test unless the module's tests started and were held open until their release. It fails here rather
   * than where the hold broke, because a throw inside the build's run or the module's body would look to the test
   * command like the failure under test.
   */
  def shouldHaveBeenHeldUntilReleased(): Unit = {
    if (started.getCount > 0)
      Assertions.fail("the held module's tests never started")
    if (!heldUntilReleased.await(checkTimeout.toMillis, TimeUnit.MILLISECONDS))
      Assertions.fail("the held module's tests were not held open until their release")
  }
}
