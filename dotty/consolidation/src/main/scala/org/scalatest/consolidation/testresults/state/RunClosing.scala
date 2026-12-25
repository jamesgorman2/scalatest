package org.scalatest.consolidation.testresults.state

import java.time.Duration
import java.time.Instant
import org.scalatest.events.TestEvent
import org.scalatest.events.Summary

private[state] final case class RunClosing(at: Instant, duration: Option[Duration], summary: Option[Summary])

private[state] object RunClosing {

  def of(event: TestEvent.RunClosing): RunClosing = {
    val summary = event match {
      case completed: TestEvent.RunCompleted => completed.summary
      case stopped: TestEvent.RunStopped     => stopped.summary
      case aborted: TestEvent.RunAborted     => aborted.summary
    }
    RunClosing(Instant.ofEpochMilli(event.timeStamp), event.duration.map(Duration.ofMillis), summary)
  }
}
