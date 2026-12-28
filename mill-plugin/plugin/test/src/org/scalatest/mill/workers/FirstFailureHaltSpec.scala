package org.scalatest.mill.workers

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class FirstFailureHaltSpec extends AnyWordSpec with should.Matchers {

  private final class HaltFixture(haltOnFailure: Boolean = true, drainThrows: Option[Throwable] = None) {
    var hadHaltedAtEachDrain: Vector[Boolean] = Vector.empty
    var drainErrors: Vector[Throwable] = Vector.empty
    val firstFailureHalt: FirstFailureHalt = new FirstFailureHalt(haltOnFailure, () => drainQueues(), thrown => drainErrors :+= thrown)

    private def drainQueues(): Unit = {
      hadHaltedAtEachDrain :+= firstFailureHalt.hasHalted
      drainThrows.foreach(throw _)
    }
  }

  "Halting at the first failure" when {
    "nothing has failed" should {
      "wait for the first failure" in {
        val firstFailureHalt = new HaltFixture().firstFailureHalt
        (firstFailureHalt.hasHalted, firstFailureHalt.haltsAtNextFailure) shouldBe ((false, true))
      }
    }

    "there is a failure" should {
      "record that `scalatest/test` has halted before it drains the queues" in {
        val fixture = new HaltFixture()
        fixture.firstFailureHalt.halt()
        fixture.hadHaltedAtEachDrain shouldBe Seq(true)
      }
      "not halt at the next failure" in {
        val fixture = new HaltFixture()
        fixture.firstFailureHalt.halt()
        fixture.firstFailureHalt.haltsAtNextFailure shouldBe false
      }
    }

    "there is a second failure" should {
      "not drain the queues again" in {
        val fixture = new HaltFixture()
        fixture.firstFailureHalt.halt()
        fixture.firstFailureHalt.halt()
        fixture.hadHaltedAtEachDrain should have size 1
      }
    }

    "draining the queues throws" should {
      "give what it threw to the error handler, and stay halted" in {
        val thrown = new IllegalStateException("the queue cannot be listed")
        val fixture = new HaltFixture(drainThrows = Some(thrown))
        fixture.firstFailureHalt.halt()
        (fixture.drainErrors, fixture.firstFailureHalt.hasHalted) shouldBe ((Seq(thrown), true))
      }
    }

    "`scalatest/test` does not halt on failure" should {
      "neither halt nor drain the queues" in {
        val fixture = new HaltFixture(haltOnFailure = false)
        fixture.firstFailureHalt.halt()
        (fixture.firstFailureHalt.hasHalted, fixture.hadHaltedAtEachDrain) shouldBe ((false, Seq.empty))
      }
      "not halt at the next failure" in {
        new HaltFixture(haltOnFailure = false).firstFailureHalt.haltsAtNextFailure shouldBe false
      }
    }
  }
}
