package org.scalatest.mill.workers

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class HaltOnFirstFailureSpec extends AnyWordSpec with should.Matchers {

  private final class Fixture(haltOnFailure: Boolean = true, drainError: Option[Throwable] = None) {
    var hasHaltedAtEachDrain: Vector[Boolean] = Vector.empty
    var drainErrors: Vector[Throwable] = Vector.empty
    val haltOnFirstFailure: HaltOnFirstFailure = new HaltOnFirstFailure(haltOnFailure, () => drainQueues(), thrown => drainErrors :+= thrown)

    private def drainQueues(): Unit = {
      hasHaltedAtEachDrain :+= haltOnFirstFailure.hasHalted
      drainError.foreach(throw _)
    }
  }

  "HaltOnFirstFailure" when {
    "nothing has failed" should {
      "be ready to halt at the next failure" in {
        val haltOnFirstFailure = new Fixture().haltOnFirstFailure
        (haltOnFirstFailure.hasHalted, haltOnFirstFailure.shouldHaltOnNextFailure) shouldBe ((false, true))
      }
    }

    "something fails" should {
      "set hasHalted before it drains the queues" in {
        val fixture = new Fixture()
        fixture.haltOnFirstFailure.halt()
        fixture.hasHaltedAtEachDrain shouldBe Seq(true)
      }
      "not be ready to halt again" in {
        val fixture = new Fixture()
        fixture.haltOnFirstFailure.halt()
        fixture.haltOnFirstFailure.shouldHaltOnNextFailure shouldBe false
      }
    }

    "something fails again" should {
      "not drain the queues again" in {
        val fixture = new Fixture()
        fixture.haltOnFirstFailure.halt()
        fixture.haltOnFirstFailure.halt()
        fixture.hasHaltedAtEachDrain should have size 1
      }
    }

    "draining the queues throws" should {
      "pass the error to the error handler, and stay halted" in {
        val thrown = new IllegalStateException("the queue cannot be listed")
        val fixture = new Fixture(drainError = Some(thrown))
        fixture.haltOnFirstFailure.halt()
        (fixture.drainErrors, fixture.haltOnFirstFailure.hasHalted) shouldBe ((Seq(thrown), true))
      }
    }

    "haltOnFailure is false" should {
      "not halt or drain the queues when something fails" in {
        val fixture = new Fixture(haltOnFailure = false)
        fixture.haltOnFirstFailure.halt()
        (fixture.haltOnFirstFailure.hasHalted, fixture.hasHaltedAtEachDrain) shouldBe ((false, Seq.empty))
      }
      "not be ready to halt at the next failure" in {
        new Fixture(haltOnFailure = false).haltOnFirstFailure.shouldHaltOnNextFailure shouldBe false
      }
    }
  }
}
