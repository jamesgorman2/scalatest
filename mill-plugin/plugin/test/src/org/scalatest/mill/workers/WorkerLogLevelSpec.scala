package org.scalatest.mill.workers

import mill.api.daemon.internal.TestReporter.LogLevel
import org.scalatest.matchers.should
import org.scalatest.mill.workers.WorkerLogLevel.clamped
import org.scalatest.wordspec.AnyWordSpec

final class WorkerLogLevelSpec extends AnyWordSpec with should.Matchers {

  "Clamping a module's test log level for its workers" when {
    "the level is Debug, below Info" should {
      "give Info" in {
        LogLevel.Debug.clamped shouldBe LogLevel.Info
      }
    }

    Seq(LogLevel.Info, LogLevel.Warn, LogLevel.Error).foreach { level =>
      s"the level is $level" should {
        "leave it unchanged" in {
          level.clamped shouldBe level
        }
      }
    }
  }
}
