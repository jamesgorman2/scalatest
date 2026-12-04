package org.scalatest.mill

/** Where a line was written: under a nested task's key on Mill's prompt, or on the test command's own streams. */
private[mill] enum LineOrigin {
  case NestedTask(key: PromptKey)
  case TestCommandStreams
}

/** Mill's console, which shows the lines that are not captured. */
private[mill] trait TaskOutputConsole {

  def write(origin: LineOrigin, line: WrittenLine): Unit
}
