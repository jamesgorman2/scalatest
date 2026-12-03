package org.scalatest.mill

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ModuleRunGateSpec extends AnyWordSpec with should.Matchers {

  /** A module run entered on a thread of its own, whose body runs until `end` is called. */
  private final class HeldModuleRun(name: String, gate: ModuleRunGate) {

    private val started = new CountDownLatch(1)
    private val released = new CountDownLatch(1)

    val moduleRun: ModuleRun[Unit] =
      new ModuleRun(RunnableModule((), ModuleName(name), RunArguments.from(Nil, Nil), TestCommandUnderTest.modulesFolder.resolve(name)), gate)

    TestThreads.start(s"tests of $name")(moduleRun.enter {
      started.countDown()
      TestThreads.await(released, s"the tests of $name were never released")
    })
    TestThreads.await(started, s"the tests of $name never started")

    def end(): Unit = {
      released.countDown()
      if (!TestThreads.awaitCondition(!moduleRun.isRunning))
        fail(s"the module run of $name never ended")
    }
  }

  /** Waits for the gate's module runs to end on a thread of its own, and tells whether that wait has returned. */
  private final class WaitForTheEnd(gate: ModuleRunGate, moduleRuns: Seq[ModuleRun[Unit]]) {

    private val returned = new CountDownLatch(1)

    TestThreads.start("wait for the module runs to end") {
      gate.awaitEnd(moduleRuns)
      returned.countDown()
    }

    // A wait that wrongly returns does so as soon as the ended module run wakes it, well within this time.
    def hasReturnedSoon: Boolean = returned.await(100, TimeUnit.MILLISECONDS)

    def hasReturned: Boolean = returned.await(TestThreads.timeout.toMillis, TimeUnit.MILLISECONDS)
  }

  "A module run gate" when {
    "two module runs it started are running" should {
      def shouldReturnOnlyOnceBothHaveEnded(endsFirst: String, endsSecond: String): Unit = {
        val gate = new ModuleRunGate
        val heldModuleRuns = Seq(endsFirst, endsSecond).map(module => module -> new HeldModuleRun(module, gate)).toMap
        val wait = new WaitForTheEnd(gate, Seq("api.test", "core.test").map(heldModuleRuns(_).moduleRun))
        heldModuleRuns(endsFirst).end()
        wait.hasReturnedSoon shouldBe false
        heldModuleRuns(endsSecond).end()
        wait.hasReturned shouldBe true
      }

      "wait for the end of both, where the first ends first" in {
        shouldReturnOnlyOnceBothHaveEnded(endsFirst = "api.test", endsSecond = "core.test")
      }

      "wait for the end of both, where the second ends first" in {
        shouldReturnOnlyOnceBothHaveEnded(endsFirst = "core.test", endsSecond = "api.test")
      }
    }
  }
}
