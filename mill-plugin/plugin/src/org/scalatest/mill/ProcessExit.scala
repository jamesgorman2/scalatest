package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.RunProcess
import scala.jdk.OptionConverters.RichOptional

private[mill] object ProcessExit {

  /** Whether the process with a PID is alive, and its start time, or `None` when the OS knows no process with that PID. */
  type ProcessLookup = Long => Option[(Boolean, Option[Instant])]

  val processHandleLookup: ProcessLookup = pid =>
    ProcessHandle.of(pid).toScala.map(handle => (handle.isAlive, handle.info.startInstant.toScala))

  def hasExited(lookup: ProcessLookup)(process: RunProcess): Boolean =
    lookup(process.pid.value).forall { (alive, startTime) =>
      // The OS may have reused the PID for a later process, which has a different start time.
      !alive || !startTime.contains(process.startTime)
    }
}
