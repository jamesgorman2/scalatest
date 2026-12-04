package org.scalatest.mill

import java.nio.charset.StandardCharsets

/**
 * A nested evaluation's `NestedTaskLines`, for a test command that stops before the consolidation starts, so that each
 * write it is given reaches the console with its key, as it was given.
 */
final class RecordedNestedTaskWrites {

  @volatile private var consoleWrites: Vector[(PromptKey, TaskWrite)] = Vector.empty

  private val capture = new TaskOutputCapture({
    case (WriteOrigin.NestedTask(key), taskWrite) => consoleWrites :+= key -> taskWrite
    case (origin, _) => throw new IllegalArgumentException(s"$origin is not a nested task")
  })

  val nestedTaskLines: NestedTaskLines = new NestedTaskLines(new TaskNodes[String](Map.empty, _ => Nil, TaskLabel(_)), new TaskLineText(StandardCharsets.UTF_8), capture)

  /** Each write that `nestedTaskLines` was given, with its key, once the test command has stopped. */
  lazy val writes: Seq[(PromptKey, TaskWrite)] = {
    capture.testCommandStoppedBeforeTheConsolidationStarted()
    consoleWrites
  }
}
