package org.scalatest.mill

private[mill] object WorkerLogLevel {

  // The `level` of Mill's `TestReporter.LogLevel.Info`. Below `Info`, Mill writes a `Running Test Class` line to the
  // workers' stderr, so the test command's workers run at `Info` or above.
  private val info: Int = 2

  def clamped(level: Int): Int = Math.max(level, info)
}
