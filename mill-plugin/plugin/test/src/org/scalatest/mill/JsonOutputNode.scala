package org.scalatest.mill

import org.scalatest.events.JsonValue
import org.scalatest.mill.JsonOutputRoot.fieldsOf
import org.scalatest.mill.JsonOutputRoot.itemsOf
import org.scalatest.mill.JsonOutputRoot.textOf

private[mill] final class JsonOutputNode(fields: Map[String, JsonValue]) {

  def kind: String = textOf(field("kind"))

  def name: String = textOf(field("name"))

  def outcome: Option[String] = fields.get("outcome").map(textOf)

  def failureMessages: Seq[String] = fields.get("failures").toSeq.flatMap(itemsOf).map(failure => textOf(fieldsOf(failure)("message")))

  def contents: Seq[JsonOutputNode] = fields.get("contents").toSeq.flatMap(itemsOf).map(node => new JsonOutputNode(fieldsOf(node)))

  /** This node and every node below it. */
  def nodes: Seq[JsonOutputNode] = this +: contents.flatMap(_.nodes)

  def holds(key: String): Boolean = fields.contains(key)

  private def field(key: String): JsonValue = fields.getOrElse(key, throw new IllegalArgumentException(s"the node has no field $key"))
}
