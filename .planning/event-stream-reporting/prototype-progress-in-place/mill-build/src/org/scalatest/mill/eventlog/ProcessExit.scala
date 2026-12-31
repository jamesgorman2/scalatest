package org.scalatest.mill.eventlog

import org.scalatest.consolidation.{Pid, RunProcess}

import java.time.Instant
import scala.jdk.OptionConverters.RichOptional

private[mill] final case class ProcessState(alive: Boolean, startTime: Option[Instant])

private[mill] object ProcessExit {

  /**
   * Return the state of a PID, or `None` when not found
   */
  type ProcessLookup = Pid => Option[ProcessState]

  val processHandleLookup: ProcessLookup = pid =>
    ProcessHandle.of(pid.value).toScala.map(handle => ProcessState(handle.isAlive, handle.info.startInstant.toScala))

  // On Linux, each JVM reads the boot time once and works out start times from it. A step of the system clock changes the
  // boot time, so two JVMs can give different start times for one process. A different start time therefore counts only
  // once the worker has ended, to detect a PID that the OS gave to a later process.
  def hasExited(lookup: ProcessLookup)(process: RunProcess, workerHasEnded: Boolean): Boolean =
    lookup(process.pid).forall(found => !found.alive || (workerHasEnded && !found.startTime.contains(process.startTime)))
}
