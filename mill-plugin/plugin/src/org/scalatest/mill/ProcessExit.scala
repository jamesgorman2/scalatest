package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.Pid
import org.scalatest.consolidation.RunProcess
import scala.jdk.OptionConverters.RichOptional

/** Whether an OS process is alive, and its start time when the OS gives one. */
private[mill] final case class ProcessState(alive: Boolean, startTime: Option[Instant])

private[mill] object ProcessExit {

  /** The state of the process with a PID, or `None` when the OS knows no process with that PID. */
  type ProcessLookup = Pid => Option[ProcessState]

  val processHandleLookup: ProcessLookup = pid =>
    ProcessHandle.of(pid.value).toScala.map(handle => ProcessState(handle.isAlive, handle.info.startInstant.toScala))

  def hasExited(lookup: ProcessLookup)(process: RunProcess): Boolean =
    lookup(process.pid).forall { state =>
      // The OS may have reused the PID for a later process, which has a different start time.
      !state.alive || !state.startTime.contains(process.startTime)
    }
}
