package org.scalatest.mill

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.scalatest.Assertions
import scala.concurrent.duration.*

/**
 * Holds a module's tests open: the body calls `holdUntilReleased`, which returns once the test releases it. Every wait
 * is bounded by `TestThreads.timeout`.
 */
private[mill] final class HeldModuleBody {

  private val started = new CountDownLatch(1)
  private val released = new CountDownLatch(1)
  private val heldUntilReleased = new CountDownLatch(1)

  /** Called by the module's body: records that it started, then blocks until its release. */
  def holdUntilReleased(): Unit = {
    started.countDown()
    TestThreads.await(released, "the held module's tests were never released")
    heldUntilReleased.countDown()
  }

  def awaitStart(): Unit = TestThreads.await(started, "the held module's tests never started")

  def release(): Unit = released.countDown()

  /**
   * Fails the test unless the module's tests started and were held open until their release. A hold that broke throws
   * inside the build's run or the module's body, where the test command would take it for the failure under test.
   */
  def shouldHaveBeenHeldUntilReleased(): Unit = shouldBeHeldUntilReleasedWithin(Duration.Zero)

  /**
   * As `shouldHaveBeenHeldUntilReleased`, but first waits for a release that can come after the test command returns.
   * Never call it where the release waits for the calling thread to park: its own wait would set the release off.
   */
  def shouldBeHeldUntilReleased(): Unit = shouldBeHeldUntilReleasedWithin(TestThreads.timeout)

  private def shouldBeHeldUntilReleasedWithin(timeout: FiniteDuration): Unit = {
    if (started.getCount > 0)
      Assertions.fail("the held module's tests never started")
    if (!heldUntilReleased.await(timeout.toMillis, TimeUnit.MILLISECONDS))
      Assertions.fail("the held module's tests were not held open until their release")
  }
}
