package org.scalatest.consolidation

import java.time.Duration
import java.time.Instant

private[consolidation] final case class TimeRange(startedAt: Option[Instant], endedAt: Option[Instant]) {

  def duration: Option[Duration] = for (start <- startedAt; end <- endedAt) yield Duration.ofMillis(end.toEpochMilli - start.toEpochMilli)
  
  def start(startedAt: Instant): TimeRange = TimeRange(Some(startedAt), endedAt)
  
  def end(endedAt: Instant): TimeRange = TimeRange(startedAt, Some(endedAt))
}

private[consolidation] object TimeRange {
  
  def startingAt(startedAt: Instant): TimeRange = TimeRange(Some(startedAt), None)
  
  def of(startedAt: Instant, endedAt: Instant): TimeRange = TimeRange(Some(startedAt), Some(endedAt))
  
  val unmeasured: TimeRange = TimeRange(None, None)
}
