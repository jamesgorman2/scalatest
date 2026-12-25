package org.scalatest.consolidation.testresults.state

import java.time.Duration
import java.time.Instant
import org.scalatest.events.TestEvent
import org.scalatest.events.Location

private[state] final case class NodeEvent(at: Instant, duration: Option[Duration], location: Option[Location], threadName: String)

private[state] object NodeEvent {

  def of(event: TestEvent.NodeOpening | TestEvent.NodeClosing): NodeEvent =
    NodeEvent(Instant.ofEpochMilli(event.timeStamp), event.duration.map(Duration.ofMillis), event.location, event.threadName)
}
