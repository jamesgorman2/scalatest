package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector
import org.scalatest.events.JsonReader
import org.scalatest.events.JsonValue

private[mill] final class JsonOutputRoot private (fields: Map[String, JsonValue]) {

  def kind: String = JsonOutputRoot.textOf(field("kind"))

  def moduleNodeNames: Seq[String] = JsonOutputRoot.itemsOf(field("contents")).map(node => JsonOutputRoot.textField(node, "name"))

  def moduleSelectors: Seq[ModuleSelector] =
    JsonOutputRoot.itemsOf(field("moduleSelectors")).map { entry =>
      ModuleSelector(
        JsonOutputRoot.textField(entry, "selector"),
        JsonOutputRoot.itemsOf(JsonOutputRoot.fieldOf(entry, "modules")).map(module => ModuleName(JsonOutputRoot.textOf(module))).toVector
      )
    }

  def holds(key: String): Boolean = node.holds(key)

  def moduleNode(name: String): JsonOutputNode =
    node.contents.find(_.name == name).getOrElse(throw new IllegalArgumentException(s"the root holds no module node $name"))

  def testOutcome(test: String): Option[String] = node.nodes.find(found => found.kind == "test" && found.name == test).flatMap(_.outcome)

  private def node: JsonOutputNode = new JsonOutputNode(fields)

  private def field(key: String): JsonValue = fields.getOrElse(key, throw new IllegalArgumentException(s"the root has no field $key"))
}

private[mill] object JsonOutputRoot {

  def read(text: String): JsonOutputRoot = new JsonOutputRoot(fieldsOf(JsonReader.read(text)))

  def fieldsOf(value: JsonValue): Map[String, JsonValue] =
    value match {
      case JsonValue.Object(fields) => fields.toMap
      case other => throw new IllegalArgumentException(s"$other is not a JSON object")
    }

  def itemsOf(value: JsonValue): Seq[JsonValue] =
    value match {
      case JsonValue.Array(items) => items
      case other => throw new IllegalArgumentException(s"$other is not a JSON array")
    }

  def textOf(value: JsonValue): String =
    value match {
      case JsonValue.Text(text) => text
      case other => throw new IllegalArgumentException(s"$other is not a JSON string")
    }

  private def textField(value: JsonValue, key: String): String = textOf(fieldOf(value, key))

  private def fieldOf(value: JsonValue, key: String): JsonValue =
    fieldsOf(value).getOrElse(key, throw new IllegalArgumentException(s"$value has no field $key"))
}
