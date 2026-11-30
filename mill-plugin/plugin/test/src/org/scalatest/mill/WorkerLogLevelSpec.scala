package org.scalatest.mill

import mill.api.daemon.internal.TestReporter.LogLevel
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class WorkerLogLevelSpec extends AnyWordSpec with should.Matchers {

  "Clamping a module's test log level for its workers" when {
    "the level is Debug, below Info" should {
      "give Info" in {
        WorkerLogLevel.clamped(LogLevel.Debug, LogLevel.Info) shouldBe LogLevel.Info
      }
    }

    Seq(LogLevel.Info, LogLevel.Warn, LogLevel.Error).foreach { level =>
      s"the level is $level" should {
        "leave it unchanged" in {
          WorkerLogLevel.clamped(level, LogLevel.Info) shouldBe level
        }
      }
    }
  }
}
