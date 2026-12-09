package org.scalatest.mill

import java.nio.charset.StandardCharsets

/**
 * A nested evaluation's `NestedTaskLines` that records each write it is given, with its key. `scalatest/test` stops
 * before the consolidation starts, so each write reaches the console unchanged.
 */
final class RecordedNestedTaskWrites {

  @volatile private var consoleWrites: Vector[(PromptKey, TaskWrite)] = Vector.empty

  private val capture = new TaskOutputCapture({
    case (WriteOrigin.NestedTask(key), taskWrite) => consoleWrites :+= key -> taskWrite
    case (origin, _) => throw new IllegalArgumentException(s"$origin is not a nested task")
  })

  val nestedTaskLines: NestedTaskLines = new NestedTaskLines(new TaskNodes[String](Map.empty, _ => Nil, TaskLabel(_)), new TaskLineText(StandardCharsets.UTF_8), capture)

  /** Stops `scalatest/test`, then gives each write that `nestedTaskLines` was given, with its key. */
  lazy val writes: Seq[(PromptKey, TaskWrite)] = {
    capture.testCommandStoppedBeforeTheConsolidationStarted()
    consoleWrites
  }
}
