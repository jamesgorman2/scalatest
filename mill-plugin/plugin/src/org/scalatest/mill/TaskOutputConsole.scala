package org.scalatest.mill

/** Where a write was made: under a nested task's key on Mill's prompt, or on the streams of an evaluation of `scalatest/test` itself. */
enum WriteOrigin {
  case NestedTask(key: PromptKey)
  case TestCommandStreams
}

/** Mill's console, which shows the writes that are not captured. */
trait TaskOutputConsole {

  def write(origin: WriteOrigin, taskWrite: TaskWrite): Unit
}
