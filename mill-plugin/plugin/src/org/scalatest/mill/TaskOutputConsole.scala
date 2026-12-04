package org.scalatest.mill

/** Where a write was made: under a nested task's key on Mill's prompt, or on the test command's own streams. */
private[mill] enum WriteOrigin {
  case NestedTask(key: PromptKey)
  case TestCommandStreams
}

/** Mill's console, which shows the writes that are not captured. */
private[mill] trait TaskOutputConsole {

  def write(origin: WriteOrigin, taskWrite: TaskWrite): Unit
}
