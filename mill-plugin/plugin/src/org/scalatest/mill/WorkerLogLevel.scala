package org.scalatest.mill

private[mill] object WorkerLogLevel {

  // At `Info` or above, Mill writes no `Running Test Class` line to the workers' stderr, so the test command's workers
  // run at `info` where the module's level is below it.
  def clamped[Level <: Comparable[Level]](level: Level, info: Level): Level =
    if (level.compareTo(info) < 0) info else level
}
