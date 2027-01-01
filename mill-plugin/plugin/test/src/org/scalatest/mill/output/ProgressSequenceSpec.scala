package org.scalatest.mill.output

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.CalculatorSuiteEvaluation
import org.scalatest.mill.SteppedTickScheduler
import org.scalatest.mill.TimedWriter
import scala.concurrent.duration.DurationInt
import scala.concurrent.duration.FiniteDuration

final class ProgressSequenceSpec extends AnyFreeSpec with should.Matchers {

  "Over a whole evaluation, progress output" - {
    "on a console that cannot redraw, followed by human-readable output, writes the first counts at once, and then writes only when the counts have changed and 10 seconds have passed" in {
      val evaluation = new CalculatorSuiteEvaluation(testCount = 5)
      val tickScheduler = new SteppedTickScheduler
      val console = new TimedWriter(tickScheduler)
      val progressOutput = new ProgressOutput(
        Seq(new CountsLines(console, interval = 10.seconds, () => tickScheduler.now, coloured = false, humanReadableOutputFollows = true)),
        tickScheduler
      )

      progressOutput.start(evaluation.consolidation)
      tickScheduler.advance(2.seconds)
      evaluation.addTestClasses()
      tickScheduler.advance(ProgressOutput.shortestGap)
      val firstCountsLineAt = tickScheduler.now
      def advanceTo(time: FiniteDuration): Unit = tickScheduler.advance(firstCountsLineAt + time - tickScheduler.now)
      advanceTo(4.seconds)
      evaluation.startSuite()
      advanceTo(7.seconds)
      evaluation.succeedNextTest()
      advanceTo(35.seconds)
      evaluation.failNextTest()
      advanceTo(38.seconds)
      progressOutput.end(evaluation.end())

      console.writes.map((writtenAt, text) => (writtenAt - firstCountsLineAt) -> text) shouldBe Seq(
        (-2100).millis -> "Discovering Suites to run...",
        0.seconds -> "Suites: 0/1. Tests: 0/0+",
        10.seconds -> "Suites: 0/1. Tests: 1/5: 1 succeeded",
        35100.millis -> "Suites: 0/1. Tests: 2/5: 1 succeeded, 1 failed"
      )
    }
  }
}
