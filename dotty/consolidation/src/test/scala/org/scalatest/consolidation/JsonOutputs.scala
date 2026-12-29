package org.scalatest.consolidation

import java.time.Instant
import scala.collection.mutable
import org.scalatest.Assertions
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.consolidation.testresults.state.NodeKind
import org.scalatest.events.TestEvent
import org.scalatest.events.JsonReader
import org.scalatest.events.JsonValue
import org.scalatest.events.JsonWriter as JsonText
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestRunPart

private[consolidation] trait JsonOutputs { this: Assertions & ConsolidatedRuns =>

  val moduleSelectedAsItself: ModuleSelector = ModuleSelector("core.test", Vector(module))

  final class JsonChunks extends Writer {

    private val received = mutable.ArrayBuffer.empty[String]

    def print(flush: Boolean)(chunk: String): Unit = received += chunk

    def println(line: String): Unit = fail(s"expected the JSON output written in chunks, but this line was written: $line")

    def flush(): Unit = ()

    def all: Vector[String] = received.toVector

    def text: String = received.mkString
  }

  final class RecordingJsonWriter(outputFilters: Set[OutputFilter] = Set.empty) extends ConsolidatedWriter {

    private val received = mutable.ArrayBuffer.empty[String]

    def apply(state: ConsolidatedTestResultState): Unit = {
      val chunks = new JsonChunks
      JsonWriter(chunks, outputFilters)(state)
      synchronized(received += chunks.text)
    }

    def texts: Vector[String] = synchronized(received.toVector)

    def text: String =
      texts match {
        case Vector(only) => only
        case other => fail(s"expected the JSON output written once, but it was written ${other.size} times")
      }

    def root: JsonValue = JsonReader.read(text)

    def module: JsonValue = written.module

    def node(kind: NodeKind, name: String): JsonValue = written.node(kind, name)

    def nodes(kind: NodeKind, name: String): Vector[JsonValue] = written.nodes(kind, name)

    def allNodes: Vector[JsonValue] = written.allNodes

    private def written: JsonOutputRoot = JsonOutputRoot(root)
  }

  final case class JsonOutputRoot(root: JsonValue) {

    /** The root, failing where its JSON text does not validate against the Mill plugin's JSON schema. */
    def schemaValidRoot: JsonValue = {
      failUnlessValidAgainstTheSchema(JsonText.write(root))
      root
    }

    def schemaValidModule(name: ModuleName): JsonValue =
      schemaValidRoot("contents").items.find(_("name") == JsonValue.Text(name.value)).getOrElse(fail(s"expected the module ${name.value}"))

    def module: JsonValue = root("contents").only

    def runNode: JsonValue = module("contents").only

    def node(kind: NodeKind, name: String): JsonValue =
      nodes(kind, name) match {
        case Vector(only) => only
        case other => fail(s"expected one ${kind.word} named $name, but found ${other.size}")
      }

    /** Every node below the root, in the order of a depth-first walk. */
    def allNodes: Vector[JsonValue] = allNodesUnder(root)

    def nodes(kind: NodeKind, name: String): Vector[JsonValue] =
      allNodes.filter(found => found.get("kind").contains(JsonValue.Text(kind.word)) && found.get("name").contains(JsonValue.Text(name)))

    private def allNodesUnder(parent: JsonValue): Vector[JsonValue] =
      parent.get("contents").fold(Vector.empty[JsonValue])(_.items.flatMap(child => child +: allNodesUnder(child)))
  }

  private def failUnlessValidAgainstTheSchema(text: String): Unit = {
    val violations = MillPluginDocuments.schemaViolationsOf(text)
    if (violations.nonEmpty) {
      fail(s"the JSON output does not validate against consolidated.schema.json: ${violations.mkString("; ")}\n$text")
    }
  }

  def jsonOutputOf(state: ConsolidatedTestResultState): JsonOutputRoot = jsonOutputWith()(state)

  def jsonOutputWith(outputFilters: OutputFilter*)(state: ConsolidatedTestResultState): JsonOutputRoot =
    JsonOutputRoot(JsonOutput.rootNode(state, outputFilters.toSet))

  def runNodeOf(run: BuiltRun): JsonValue = jsonOutputOf(stateOfRuns(run)).runNode

  def jsonOutputOfRunHolding(topLevelSuites: BuiltNode.Suite*): JsonOutputRoot = jsonOutputOf(stateOfRunHolding(topLevelSuites*))

  def jsonOutputOfRunFrom(eventLog: String): JsonOutputRoot = jsonOutputOf(stateOfRunFrom(TestRunPart.Events(eventLog)))

  def startedWithModuleSelected(clock: () => Instant = clockAt(0L)): ConsolidatedTestResultStateBuilder = startedSelecting(Vector(moduleSelectedAsItself), clock)

  def jsonOutputAfter(act: ConsolidatedTestResultStateBuilder => Unit): RecordingJsonWriter = jsonOutputAfter(clockAt(0L))(act)

  def jsonOutputAfter(clock: () => Instant)(act: ConsolidatedTestResultStateBuilder => Unit): RecordingJsonWriter = {
    val json = new RecordingJsonWriter
    endAfter(startedWithModuleSelected(clock), Vector(json))(act)
    json
  }

  def jsonOutputOfRun(events: Vector[RunEvent]): RecordingJsonWriter = jsonOutputAfter(_.addRunOf(events))

  def runEvent(event: TestEvent): RunEvent = RunEvent.of(TestEventLogEvent.ScalaTestEvent(None, event))

  def text(value: String): JsonValue = JsonValue.Text(value)

  def integer(value: Long): JsonValue = JsonValue.Integer(value)

  def bool(value: Boolean): JsonValue = JsonValue.Bool(value)

  def objectOf(fields: (String, JsonValue)*): JsonValue = JsonValue.Object(fields.toVector)

  def arrayOf(items: JsonValue*): JsonValue = JsonValue.Array(items.toVector)

  extension (value: JsonValue) {

    def keys: Vector[String] =
      value match {
        case JsonValue.Object(fields) => fields.map(_._1)
        case other => fail(s"expected an object, but found $other")
      }

    def get(key: String): Option[JsonValue] =
      value match {
        case JsonValue.Object(fields) => fields.collectFirst { case (`key`, found) => found }
        case other => fail(s"expected an object, but found $other")
      }

    def apply(key: String): JsonValue = get(key).getOrElse(fail(s"expected the key $key among ${value.keys}"))

    def items: Vector[JsonValue] =
      value match {
        case JsonValue.Array(items) => items
        case other => fail(s"expected an array, but found $other")
      }

    def only: JsonValue =
      items match {
        case Vector(item) => item
        case other => fail(s"expected one item, but found ${other.size}")
      }
  }
}
