package org.scalatest.consolidation.testresults.state

import java.time.{ Duration, Instant }

final case class TimeRange(startedAt: Option[Instant], endedAt: Option[Instant]) {

  def duration: Option[Duration] = for (start <- startedAt; end <- endedAt) yield {
    Duration.ofMillis(end.toEpochMilli - start.toEpochMilli)
  }

  private[consolidation] def end(endedAt: Instant): TimeRange = TimeRange(startedAt, Some(endedAt))
}

object TimeRange {

  private[consolidation] def startingAt(startedAt: Instant): TimeRange = TimeRange(Some(startedAt), None)

  private[consolidation] val unmeasured: TimeRange = TimeRange(None, None)
}
