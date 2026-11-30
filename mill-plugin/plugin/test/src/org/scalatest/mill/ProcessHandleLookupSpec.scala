package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.Pid
import org.scalatest.consolidation.RunProcess
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should

final class ProcessHandleLookupSpec extends AnyFreeSpec with should.Matchers {

  private def testProcessWithStartTime(startTimeFrom: Instant => Instant): RunProcess = {
    val testProcess = ProcessHandle.current()
    RunProcess(Pid(testProcess.pid), startTimeFrom(testProcess.info.startInstant.orElseThrow()))
  }

  private def hasExited(process: RunProcess): Boolean =
    ProcessExit.hasExited(ProcessExit.processHandleLookup)(process)

  "Whether a run's process has exited, looked up through the OS's process handles," - {
    "is no for this test's own process with its start time" in {
      hasExited(testProcessWithStartTime(identity)) shouldBe false
    }

    "is yes for this test's PID with another start time" in {
      hasExited(testProcessWithStartTime(_.minusSeconds(1))) shouldBe true
    }
  }
}
