package org.scalatest.consolidation

import org.scalactic.source.Position
import org.scalatest.consolidation.testresults.state.BuildTool
import org.scalatest.events.*

import java.time.{ Duration, Instant }

object JsonValues {
  type Field = (String, Option[JsonValue])

  extension (instant: Instant) {
    def toJson: JsonValue = JsonValue.Integer(instant.toEpochMilli)
    def someJson: Option[JsonValue] = Some(instant.toJson)
  }

  extension (duration: Duration) {
    def toJson: JsonValue = JsonValue.Integer(duration.toMillis)
  }

  extension (fields: Vector[Field]) {
    def toJson: JsonValue = JsonValue.Object(fields.collect { case (key, Some(value)) => key -> value })
    def someJson: Option[JsonValue] = Some(fields.toJson)
  }

  extension (buildTool: BuildTool) {
    def toJson: JsonValue =
      Vector(
        "name" -> Some(JsonValue.Text(buildTool.name)),
        "version" -> Some(JsonValue.Text(buildTool.version))
      ).toJson
    def someJson: Option[JsonValue] = Some(buildTool.toJson)
  }

  extension (summary: Summary) {
    def toJson: JsonValue =
      JsonValue.Object(
        Vector(
          "testsSucceededCount" -> summary.testsSucceededCount,
          "testsFailedCount" -> summary.testsFailedCount,
          "testsIgnoredCount" -> summary.testsIgnoredCount,
          "testsPendingCount" -> summary.testsPendingCount,
          "testsCanceledCount" -> summary.testsCanceledCount,
          "suitesCompletedCount" -> summary.suitesCompletedCount,
          "suitesAbortedCount" -> summary.suitesAbortedCount,
          "scopesPendingCount" -> summary.scopesPendingCount
        ).map((key, count) => key -> JsonValue.Integer(count.toLong))
      )
  }

  extension (moduleSelector: ModuleSelector) {
    def toJson: JsonValue =
      Vector(
        "selector" -> Some(JsonValue.Text(moduleSelector.text)),
        "modules" -> Some(JsonValue.Array(moduleSelector.modules.map(module => JsonValue.Text(module.value))))
      ).toJson
  }

  extension (frame: DecodedStackFrame) {
    def toJson: JsonValue =
      Vector[Field](
        "className" -> Some(JsonValue.Text(frame.className)),
        "methodName" -> Some(JsonValue.Text(frame.methodName)),
        "fileName" -> frame.fileName.map(JsonValue.Text(_)),
        "lineNumber" -> frame.lineNumber.filter(_ >= 0).map(line => JsonValue.Integer(line.toLong)),
        "isNative" -> Option.when(frame.isNative)(JsonValue.Bool(true))
      ).toJson
  }

  extension (configMap: Map[String, String]) {
    def toJson: JsonValue =
      JsonValue.Object(configMap.toVector.sortBy((key, _) => key).map((key, value) => key -> JsonValue.Text(value)))
  }

  extension (location: Location) {
    def someJson: Option[JsonValue] =
      location match {
        case TopOfClass(className)            =>
          Vector[Field]("className" -> Some(JsonValue.Text(className))).someJson
        case TopOfMethod(className, methodId) =>
          Vector[Field]("className" -> Some(JsonValue.Text(className)), "methodId" -> Some(JsonValue.Text(methodId))).someJson
        case line: LineInFile                 =>
          (line.fileFields :+ ("lineNumber" -> Some(JsonValue.Integer(line.lineNumber.toLong)))).someJson
        case SeeStackDepthException           =>
          None
      }
    
     def fileFields: Vector[Field] =
      location match {
        case line: LineInFile =>
          Vector(fileField(Some(line.fileName), line.filePathname))
        case _                =>
          Vector.empty
      }
  }

  def fileField(fileName: Option[String], filePathname: Option[String]): Field =
    filePathname
      .filterNot(_ == Position.unfilledFilePathname)
      .fold[Field]("fileName" -> fileName.map(JsonValue.Text(_)))(path => "filePath" -> Some(JsonValue.Text(path)))
}
