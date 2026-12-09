package org.scalatest.mill

import mill.api.daemon.internal.TestReporter.LogLevel

private[mill] object WorkerLogLevel {

  // Below `Info`, Mill writes a `Running Test Class` line to the workers' stderr, so the workers of `scalatest/test` run at
  // `Info` or above.
  def clamped(level: LogLevel): LogLevel = if (level.level < LogLevel.Info.level) LogLevel.Info else level
}
