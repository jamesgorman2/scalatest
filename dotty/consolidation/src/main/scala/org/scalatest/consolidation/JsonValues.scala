package org.scalatest.consolidation

import org.scalatest.events.JsonValue

import java.time.{ Duration, Instant }

object JsonValues {
  type Field = (String, Option[JsonValue])
  
  def epochMillis(at: Instant): JsonValue = JsonValue.Integer(at.toEpochMilli)

  def millis(duration: Duration): JsonValue = JsonValue.Integer(duration.toMillis)
  
  def objectOf(fields: Vector[Field]): JsonValue =
    JsonValue.Object(fields.collect { case (key, Some(value)) => key -> value })

}
