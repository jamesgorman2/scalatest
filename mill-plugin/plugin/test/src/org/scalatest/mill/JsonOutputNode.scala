package org.scalatest.mill

import org.scalatest.consolidation.CapturedLine
import org.scalatest.events.JsonValue
import org.scalatest.mill.JsonOutputRoot.fieldsOf
import org.scalatest.mill.JsonOutputRoot.integerOf
import org.scalatest.mill.JsonOutputRoot.itemsOf
import org.scalatest.mill.JsonOutputRoot.textOf

private[mill] final class JsonOutputNode(fields: Map[String, JsonValue]) {

  def kind: String = textOf(field("kind"))

  def name: String = textOf(field("name"))

  def outcome: Option[String] = fields.get("outcome").map(textOf)

  def failureMessages: Seq[String] = fields.get("failures").toSeq.flatMap(itemsOf).map(failure => textOf(fieldsOf(failure)("message")))

  def contents: Seq[JsonOutputNode] = fields.get("contents").toSeq.flatMap(itemsOf).map(node => new JsonOutputNode(fieldsOf(node)))

  def runs: Seq[JsonOutputNode] = contents.filter(_.kind == "run")

  def forkGroup: Option[Long] = fields.get("forkGroup").map(integerOf)

  def startedAt: Long = integerOf(field("startedAt"))

  def endedAt: Long = integerOf(field("endedAt"))

  def duration: Long = integerOf(field("duration"))

  /** The node's stdio output items, each as the line captured from its stream. */
  def capturedLines: Seq[CapturedLine] =
    fields.get("output").toSeq.flatMap(itemsOf).map(fieldsOf).filter(item => textOf(item("kind")) == "stdio").map { item =>
      textOf(item("stream")) match {
        case "stdout" => CapturedLine.Stdout(textOf(item("text")))
        case "stderr" => CapturedLine.Stderr(textOf(item("text")))
        case stream => throw new IllegalArgumentException(s"$stream is not a stream")
      }
    }

  def holds(key: String): Boolean = fields.contains(key)

  def field(key: String): JsonValue = fields.getOrElse(key, throw new IllegalArgumentException(s"the node has no field $key"))
}
