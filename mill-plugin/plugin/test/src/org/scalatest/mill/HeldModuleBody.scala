package org.scalatest.mill

import java.util.concurrent.CountDownLatch
import org.scalatest.Assertions

/**
 * Holds a module's tests open: the body calls `holdUntilReleased`, which returns once the test releases it. Every wait
 * is bounded by `TestThreads.timeout`.
 */
private[mill] final class HeldModuleBody {

  private val started = new CountDownLatch(1)
  private val released = new CountDownLatch(1)
  @volatile private var heldUntilReleased = false

  /** Called by the module's body: records that it started, then blocks until its release. */
  def holdUntilReleased(): Unit = {
    started.countDown()
    TestThreads.await(released, "the held module's tests were never released")
    heldUntilReleased = true
  }

  def awaitStart(): Unit = TestThreads.await(started, "the held module's tests never started")

  def release(): Unit = released.countDown()

  /**
   * Fails the test unless the module's tests started and were held open until their release. A hold that broke throws
   * inside the build's run or the module's body, where the test command would take it for the failure under test.
   */
  def shouldHaveBeenHeldUntilReleased(): Unit = {
    if (started.getCount > 0)
      Assertions.fail("the held module's tests never started")
    if (!heldUntilReleased)
      Assertions.fail("the held module's tests were not held open until their release")
  }
}
