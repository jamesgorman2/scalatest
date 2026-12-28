package org.scalatest.mill

import org.scalatest.consolidation.CapturedIO
import org.scalatest.consolidation.ForkGroup
import org.scalatest.events.JsonValue
import org.scalatest.events.TestClassName
import org.scalatest.mill.JsonOutputRoot.fieldsOf
import org.scalatest.mill.JsonOutputRoot.integerOf
import org.scalatest.mill.JsonOutputRoot.itemsOf
import org.scalatest.mill.JsonOutputRoot.textOf

private[mill] final class JsonOutputNode(fields: Map[String, JsonValue]) {

  def kind: String = textOf(field("kind"))

  def name: String = textOf(field("name"))

  def outcome: Option[String] = fields.get("outcome").map(textOf)

  def reason: Option[String] = fields.get("reason").map(textOf)

  def failed: Boolean = field("failed") == JsonValue.Bool(true)

  def failureMessages: Seq[String] = fields.get("failures").toSeq.flatMap(itemsOf).map(failure => textOf(fieldsOf(failure)("message")))

  def contents: Seq[JsonOutputNode] = fields.get("contents").toSeq.flatMap(itemsOf).map(node => new JsonOutputNode(fieldsOf(node)))

  def runs: Seq[JsonOutputNode] = contents.filter(_.kind == "run")

  /** Every node below this one, each before the nodes below it. */
  def descendants: Seq[JsonOutputNode] = contents.flatMap(node => node +: node.descendants)

  /** The first node with the kind and name, below this one. */
  def descendantNamed(kind: String, name: String): JsonOutputNode =
    descendants
      .find(node => node.kind == kind && node.name == name)
      .getOrElse(throw new IllegalArgumentException(s"the node does not contain a $kind node named $name"))

  /** The first suite node of the test class, below this one. */
  def suiteNode(testClass: TestClassName): JsonOutputNode =
    suiteNodes(testClass).headOption
      .getOrElse(throw new IllegalArgumentException(s"the node does not contain a suite node of ${testClass.value}"))

  /** Every suite node of the test class, below this one. */
  def suiteNodes(testClass: TestClassName): Seq[JsonOutputNode] =
    descendants.filter(node => node.kind == "suite" && node.classNameOfLocation == testClass)

  /** True if this suite reported that it completed. */
  def hasCompleted: Boolean = holds("endedAt") && outcome.isEmpty

  def forkGroup: Option[ForkGroup] = fields.get("forkGroup").map(position => ForkGroup.at(integerOf(position).toInt))

  def startedAt: Long = integerOf(field("startedAt"))

  def endedAt: Long = integerOf(field("endedAt"))

  def duration: Long = integerOf(field("duration"))

  def capturedLines: Seq[CapturedIO] =
    fields.get("output").toSeq.flatMap(itemsOf).map(fieldsOf).filter(item => textOf(item("kind")) == "stdio").map { item =>
      textOf(item("stream")) match {
        case "stdout" => CapturedIO.Stdout(textOf(item("text")))
        case "stderr" => CapturedIO.Stderr(textOf(item("text")))
        case stream => throw new IllegalArgumentException(s"$stream is not a stream")
      }
    }

  def holds(key: String): Boolean = fields.contains(key)

  def keysHeld(keys: String*): Seq[String] = keys.filter(holds)

  private def classNameOfLocation: TestClassName = TestClassName(textOf(fieldsOf(field("location"))("className")))

  def field(key: String): JsonValue =
    fields.getOrElse(key, throw new IllegalArgumentException(s"the node does not have a field $key"))
}
