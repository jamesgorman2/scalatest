package org.scalatest.mill.eventlog

import java.time.Instant
import java.time.temporal.ChronoUnit
import org.scalatest.consolidation.Pid
import org.scalatest.consolidation.RunProcess
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ProcessExitSpec extends AnyWordSpec with should.Matchers {

  private val startTime = Instant.parse("2026-11-30T10:15:30Z")
  private val process = RunProcess(Pid(4242), startTime)

  private def hasExitedWhenTheLookupGives(found: Option[ProcessState], workerHasEnded: Boolean): Boolean =
    ProcessExit.hasExited(_ => found)(process, workerHasEnded)

  "Whether a run's process has exited" when {
    "the lookup gives no process for its PID" should {
      "be yes" in {
        hasExitedWhenTheLookupGives(None, workerHasEnded = false) shouldBe true
      }
    }

    "the process with its PID is dead" should {
      "be yes" in {
        hasExitedWhenTheLookupGives(Some(ProcessState(alive = false, startTime = Some(startTime))), workerHasEnded = false) shouldBe true
      }
    }

    "the process with its PID is alive and has another start time" should {
      val withAnotherStartTime = ProcessState(alive = true, startTime = Some(startTime.plus(1, ChronoUnit.HOURS)))

      "be no while the worker has not ended" in {
        hasExitedWhenTheLookupGives(Some(withAnotherStartTime), workerHasEnded = false) shouldBe false
      }

      "be yes once the worker has ended, because the OS has reused the PID" in {
        hasExitedWhenTheLookupGives(Some(withAnotherStartTime), workerHasEnded = true) shouldBe true
      }
    }

    "the process with its PID is alive and has no start time" should {
      val withoutStartTime = ProcessState(alive = true, startTime = None)

      "be no while the worker has not ended" in {
        hasExitedWhenTheLookupGives(Some(withoutStartTime), workerHasEnded = false) shouldBe false
      }

      "be yes once the worker has ended" in {
        hasExitedWhenTheLookupGives(Some(withoutStartTime), workerHasEnded = true) shouldBe true
      }
    }

    "the process with its PID is alive and started at the same time" should {
      "be no" in {
        hasExitedWhenTheLookupGives(Some(ProcessState(alive = true, startTime = Some(startTime))), workerHasEnded = true) shouldBe false
      }
    }
  }
}
