package org.scalatest.mill.eventlog

import java.time.Instant
import org.scalatest.consolidation.Pid
import org.scalatest.consolidation.RunProcess
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ProcessExitSpec extends AnyWordSpec with should.Matchers {

  private val startTime = Instant.parse("2026-11-30T10:15:30Z")
  private val process = RunProcess(Pid(4242), startTime)

  private def hasExitedWhenTheLookupGives(found: Option[ProcessState]): Boolean =
    ProcessExit.hasExited(_ => found)(process)

  "Whether a run's process has exited" when {
    "the lookup gives no process for its PID" should {
      "be yes" in {
        hasExitedWhenTheLookupGives(None) shouldBe true
      }
    }

    "the process with its PID is dead" should {
      "be yes" in {
        hasExitedWhenTheLookupGives(Some(ProcessState(alive = false, startTime = Some(startTime)))) shouldBe true
      }
    }

    "the process with its PID is alive and started at another time, so the OS has reused the PID" should {
      "be yes" in {
        hasExitedWhenTheLookupGives(Some(ProcessState(alive = true, startTime = Some(startTime.plusSeconds(1))))) shouldBe true
      }
    }

    "the process with its PID is alive and has no start time" should {
      "be yes" in {
        hasExitedWhenTheLookupGives(Some(ProcessState(alive = true, startTime = None))) shouldBe true
      }
    }

    "the process with its PID is alive and started at the same time" should {
      "be no" in {
        hasExitedWhenTheLookupGives(Some(ProcessState(alive = true, startTime = Some(startTime)))) shouldBe false
      }
    }
  }
}
