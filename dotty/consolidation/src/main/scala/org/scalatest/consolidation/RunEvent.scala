package org.scalatest.consolidation

import java.time.Instant
import java.time.format.DateTimeParseException
import org.scalatest.events.MalformedTestEventLogException
import org.scalatest.events.TestEvent
import org.scalatest.events.TestEventLogDecoder
import org.scalatest.events.TestEventLogEncoder
import org.scalatest.events.TestEventLogEvent

/**
 * One event of a run's test event log, as returned by [[RunEvent.decode]]. Only the run's process can be read from it.
 * The other content of the event is internal.
 *
 * @param process the run's process, if this is its `runStarted` event
 */
final class RunEvent private (private[consolidation] val decoded: TestEventLogEvent, val process: Option[RunProcess]) {

  /**
   * True if a node of the consolidation can fail when this event is added to its run. The event does not always fail a
   * node. For example, a `RunAborted` event after a `RunCompleted` event has no effect.
   */
  private[scalatest] def canFailANode: Boolean =
    decoded match {
      case TestEventLogEvent.ScalaTestEvent(_, _: (TestEvent.NodeFailure | TestEvent.RunStopped | TestEvent.RunAborted)) => true
      case TestEventLogEvent.RunEnded(outcome)                                                                           => outcome.isAbnormal
      case _                                                                                                             => false
    }
}

opaque type Pid = Long

object Pid {

  def apply(value: Long): Pid = value

  extension (pid: Pid) {
    def value: Long = pid
  }
}

/** The process a run ran in, as its `runStarted` event names it. */
final case class RunProcess(pid: Pid, startTime: Instant)

object RunEvent {

  /**
   * Decodes one whole line of a run's test event log, given without its line end.
   *
   * @throws org.scalatest.events.MalformedTestEventLogException if the line cannot be decoded; its message names the line and why
   */
  def decode(line: String): RunEvent = {
    val event = TestEventLogDecoder.decode(line)
    try {
      of(event)
    } catch {
      case malformed: MalformedTestEventLogException => throw new MalformedTestEventLogException(line, malformed.reason)
    }
  }

  private[scalatest] def of(event: TestEventLogEvent): RunEvent =
    event match {
      case TestEventLogEvent.RunStarted(pid, startTime) =>
        new RunEvent(event, Some(RunProcess(Pid(pid), startInstant(pid, startTime))))
      case _ =>
        new RunEvent(event, None)
    }

  private def startInstant(pid: Long, startTime: String): Instant =
    try {
      Instant.parse(startTime)
    } catch {
      case _: DateTimeParseException =>
        val line = TestEventLogEncoder.runStarted(pid, startTime).stripSuffix("\n")
        throw new MalformedTestEventLogException(line, s"the run's start time is not an instant: $startTime")
    }
}
