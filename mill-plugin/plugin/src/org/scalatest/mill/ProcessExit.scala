package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.Pid
import org.scalatest.consolidation.RunProcess
import scala.jdk.OptionConverters.RichOptional

private[mill] final case class ProcessState(alive: Boolean, startTime: Option[Instant]) {

  // A live process with a start time other than `startedAt` is a later process that the OS gave the same PID.
  def isRunning(startedAt: Instant): Boolean = alive && startTime.contains(startedAt)
}

private[mill] object ProcessExit {

  /** The state of the process with a PID, or `None` when the OS does not know of any process with that PID. */
  type ProcessLookup = Pid => Option[ProcessState]

  val processHandleLookup: ProcessLookup = pid =>
    ProcessHandle.of(pid.value).toScala.map(handle => ProcessState(handle.isAlive, handle.info.startInstant.toScala))

  def hasExited(lookup: ProcessLookup)(process: RunProcess): Boolean =
    lookup(process.pid).forall(!_.isRunning(process.startTime))
}
