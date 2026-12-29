package org.scalatest.consolidation.testresults.state

import java.time.Duration
import java.time.Instant
import org.scalatest.events.RunOutcome
import org.scalatest.events.Summary
import org.scalatest.events.TestEvent

private[state] final case class RunClosing(at: Instant, outcome: RunOutcome, duration: Option[Duration], summary: Option[Summary])

private[state] object RunClosing {

  def of(event: TestEvent.RunClosing): RunClosing = {
    val (outcome, summary) = event match {
      case completed: TestEvent.RunCompleted => (RunOutcome.Completed, completed.summary)
      case stopped: TestEvent.RunStopped     => (RunOutcome.Stopped, stopped.summary)
      case aborted: TestEvent.RunAborted     => (RunOutcome.Aborted, aborted.summary)
    }
    RunClosing(Instant.ofEpochMilli(event.timeStamp), outcome, event.duration.map(Duration.ofMillis), summary)
  }
}
