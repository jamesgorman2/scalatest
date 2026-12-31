package org.scalatest.mill.workers

import mill.api.daemon.internal.TestReporter.LogLevel
import mill.api.daemon.internal.TestReporter.LogLevel.Info

private[mill] object WorkerLogLevel {
  extension (level: LogLevel) {

    // Below `Info`, Mill writes a `Running Test Class` line to the workers' stderr.
    def clamped: LogLevel = if (level.level < Info.level) Info else level
  }
}
