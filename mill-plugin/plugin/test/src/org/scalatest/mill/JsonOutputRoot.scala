package org.scalatest.mill

import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector
import org.scalatest.events.JsonReader
import org.scalatest.events.JsonValue

private[mill] final class JsonOutputRoot private (node: JsonOutputNode) {

  def kind: String = node.kind

  def moduleNodeNames: Seq[String] = node.contents.map(_.name)

  def moduleSelectors: Seq[ModuleSelector] =
    JsonOutputRoot.itemsOf(node.field("moduleSelectors")).map { entry =>
      ModuleSelector(
        JsonOutputRoot.textField(entry, "selector"),
        JsonOutputRoot.itemsOf(JsonOutputRoot.fieldOf(entry, "modules")).map(module => ModuleName(JsonOutputRoot.textOf(module))).toVector
      )
    }

  def buildTool: BuildTool = {
    val buildTool = node.field("buildTool")
    BuildTool(JsonOutputRoot.textField(buildTool, "name"), JsonOutputRoot.textField(buildTool, "version"))
  }

  def startedAt: Long = node.startedAt

  def endedAt: Long = node.endedAt

  def duration: Long = node.duration

  def failureMessages: Seq[String] = node.failureMessages

  def capturedLines: Seq[CapturedLine] = node.capturedLines

  def capturedLinesOf(module: ModuleName): Seq[CapturedLine] = moduleNodesNamed(module).flatMap(_.capturedLines)

  def holds(key: String): Boolean = node.holds(key)

  def keysHeld(keys: String*): Seq[String] = node.keysHeld(keys*)

  def moduleNode(name: ModuleName): JsonOutputNode =
    moduleNodesNamed(name).headOption.getOrElse(throw new IllegalArgumentException(s"the root holds no module node ${name.value}"))

  def runsOf(module: ModuleName): Seq[JsonOutputNode] = moduleNodesNamed(module).flatMap(_.runs)

  /** The one test node named `name`, in any module. */
  def testNode(name: String): JsonOutputNode =
    testNodesNamed(name) match {
      case Seq(test) => test
      case tests => throw new IllegalArgumentException(s"the root holds ${tests.size} test nodes named $name, not one")
    }

  /** The test nodes named `name`, in any module. */
  def testNodesNamed(name: String): Seq[JsonOutputNode] = node.descendants.filter(descendant => descendant.kind == "test" && descendant.name == name)

  private def moduleNodesNamed(module: ModuleName): Seq[JsonOutputNode] = node.contents.filter(_.name == module.value)
}

private[mill] object JsonOutputRoot {

  def read(text: String): JsonOutputRoot = new JsonOutputRoot(new JsonOutputNode(fieldsOf(JsonReader.read(text))))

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

  def integerOf(value: JsonValue): Long =
    value match {
      case JsonValue.Integer(number) => number
      case other => throw new IllegalArgumentException(s"$other is not a JSON integer")
    }

  private def textField(value: JsonValue, key: String): String = textOf(fieldOf(value, key))

  private def fieldOf(value: JsonValue, key: String): JsonValue =
    fieldsOf(value).getOrElse(key, throw new IllegalArgumentException(s"$value has no field $key"))
}
