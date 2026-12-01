package org.scalatest.mill

import org.scalatest.events.JsonReader
import org.scalatest.events.JsonValue

private[mill] final class JsonOutputRoot private (fields: Map[String, JsonValue]) {

  def kind: String = JsonOutputRoot.textOf(field("kind"))

  def moduleNodeNames: Seq[String] = JsonOutputRoot.itemsOf(field("contents")).map(node => JsonOutputRoot.textField(node, "name"))

  def moduleSelectorValues: Seq[String] = JsonOutputRoot.itemsOf(field("moduleSelectors")).map(entry => JsonOutputRoot.textField(entry, "selector"))

  def moduleSelectors: Seq[JsonOutputRoot.ModuleSelectorEntry] =
    JsonOutputRoot.itemsOf(field("moduleSelectors")).map { entry =>
      JsonOutputRoot.ModuleSelectorEntry(JsonOutputRoot.textField(entry, "selector"), JsonOutputRoot.itemsOf(JsonOutputRoot.fieldOf(entry, "modules")).map(JsonOutputRoot.textOf))
    }

  private def field(key: String): JsonValue = fields.getOrElse(key, throw new IllegalArgumentException(s"the root has no field $key"))
}

private[mill] object JsonOutputRoot {

  final case class ModuleSelectorEntry(selector: String, modules: Seq[String])

  def read(text: String): JsonOutputRoot = new JsonOutputRoot(fieldsOf(JsonReader.read(text)))

  private def fieldsOf(value: JsonValue): Map[String, JsonValue] =
    value match {
      case JsonValue.Object(fields) => fields.toMap
      case other => throw new IllegalArgumentException(s"$other is not a JSON object")
    }

  private def itemsOf(value: JsonValue): Seq[JsonValue] =
    value match {
      case JsonValue.Array(items) => items
      case other => throw new IllegalArgumentException(s"$other is not a JSON array")
    }

  private def textOf(value: JsonValue): String =
    value match {
      case JsonValue.Text(text) => text
      case other => throw new IllegalArgumentException(s"$other is not a JSON string")
    }

  private def textField(value: JsonValue, key: String): String = textOf(fieldOf(value, key))

  private def fieldOf(value: JsonValue, key: String): JsonValue =
    fieldsOf(value).getOrElse(key, throw new IllegalArgumentException(s"$value has no field $key"))
}
