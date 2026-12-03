package org.scalatest.mill

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ModuleRunGateSpec extends AnyWordSpec with should.Matchers {

  private val apiTest = ModuleName("api.test")
  private val coreTest = ModuleName("core.test")

  private final class HeldModuleRun(moduleName: ModuleName, gate: ModuleRunGate) {

    private val body = new HeldModuleBody

    val moduleRun: ModuleRun[Unit] = TestModuleRuns.of(moduleName, gate)

    TestThreads.start(s"tests of ${moduleName.value}")(moduleRun.enter(body.holdUntilReleased()))
    body.awaitStart()

    def end(): Unit = {
      body.release()
      if (!TestThreads.awaitCondition(!moduleRun.isRunning))
        fail(s"the module run of ${moduleName.value} never ended")
    }
  }

  private final class WaitForTheEnd(gate: ModuleRunGate, moduleRuns: Seq[ModuleRun[Unit]]) {

    private val returned = new CountDownLatch(1)

    private val waiting = TestThreads.start("wait for the module runs to end") {
      gate.awaitEnd(moduleRuns)
      returned.countDown()
    }

    // If the wait parked only after the first module run ended, only the second end would wake it, and a wait that does
    // not check again once woken would pass this test.
    if (!TestThreads.awaitCondition(TestThreads.isParked(waiting)))
      fail("the wait for the module runs to end never parked")

    // A wait that wrongly returns does so as soon as the ended module run wakes it, well within this time.
    def hasReturnedSoon: Boolean = returned.await(100, TimeUnit.MILLISECONDS)

    def hasReturned: Boolean = returned.await(TestThreads.timeout.toMillis, TimeUnit.MILLISECONDS)
  }

  "A module run gate" when {
    "two module runs it started are running" should {
      def shouldReturnOnlyOnceBothHaveEnded(endsFirst: ModuleName, endsSecond: ModuleName): Unit = {
        val gate = new ModuleRunGate
        val heldModuleRuns = Seq(endsFirst, endsSecond).map(moduleName => moduleName -> new HeldModuleRun(moduleName, gate)).toMap
        val wait = new WaitForTheEnd(gate, Seq(apiTest, coreTest).map(heldModuleRuns(_).moduleRun))
        heldModuleRuns(endsFirst).end()
        wait.hasReturnedSoon shouldBe false
        heldModuleRuns(endsSecond).end()
        wait.hasReturned shouldBe true
      }

      "wait for the end of both, where api.test ends first" in {
        shouldReturnOnlyOnceBothHaveEnded(endsFirst = apiTest, endsSecond = coreTest)
      }

      "wait for the end of both, where core.test ends first" in {
        shouldReturnOnlyOnceBothHaveEnded(endsFirst = coreTest, endsSecond = apiTest)
      }
    }
  }
}
