package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.Pid
import org.scalatest.consolidation.RunProcess
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ProcessExitSpec extends AnyWordSpec with should.Matchers {

  private val startTime = Instant.parse("2026-11-30T10:15:30Z")
  private val process = RunProcess(Pid(4242), startTime)

  private def hasExitedWhenTheLookupGives(found: Option[(Boolean, Option[Instant])]): Boolean =
    ProcessExit.hasExited(_ => found)(process)

  "Whether a run's process has exited" when {
    "the OS knows no process with its PID" should {
      "be yes" in {
        hasExitedWhenTheLookupGives(None) shouldBe true
      }
    }

    "the process with its PID is dead" should {
      "be yes" in {
        hasExitedWhenTheLookupGives(Some((false, Some(startTime)))) shouldBe true
      }
    }

    "the process with its PID is alive and started at another time, so the OS has reused the PID" should {
      "be yes" in {
        hasExitedWhenTheLookupGives(Some((true, Some(startTime.plusSeconds(1))))) shouldBe true
      }
    }

    "the process with its PID is alive and the OS gives no start time" should {
      "be yes" in {
        hasExitedWhenTheLookupGives(Some((true, None))) shouldBe true
      }
    }

    "the process with its PID is alive and started at the same time" should {
      "be no" in {
        hasExitedWhenTheLookupGives(Some((true, Some(startTime)))) shouldBe false
      }
    }
  }

  private def testProcessWithStartTime(startTimeFrom: Instant => Instant): RunProcess = {
    val testProcess = ProcessHandle.current()
    RunProcess(Pid(testProcess.pid), startTimeFrom(testProcess.info.startInstant.orElseThrow()))
  }

  "Whether a run's process has exited, looked up through the OS's process handles" when {
    "the process is this test's own, with its start time" should {
      "be no" in {
        ProcessExit.hasExited(ProcessExit.processHandleLookup)(testProcessWithStartTime(identity)) shouldBe false
      }
    }

    "the process has this test's PID and another start time" should {
      "be yes" in {
        ProcessExit.hasExited(ProcessExit.processHandleLookup)(testProcessWithStartTime(_.minusSeconds(1))) shouldBe true
      }
    }
  }
}
