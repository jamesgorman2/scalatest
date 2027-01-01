package org.scalatest.mill.output

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.CalculatorSuiteEvaluation
import org.scalatest.mill.InMemoryProgressFile
import org.scalatest.mill.SteppedTickScheduler
import org.scalatest.mill.TimedWriter
import scala.concurrent.duration.DurationInt
import scala.concurrent.duration.FiniteDuration

final class ProgressSequenceSpec extends AnyFreeSpec with should.Matchers {

  /**
   * One evaluation of a suite with 5 tests. Each time is counted from the first tick after the suite's test class became
   * known.
   */
  private final class Timeline(progressOutputTo: (TimedWriter, SteppedTickScheduler) => ProgressOutput) {

    val evaluation: CalculatorSuiteEvaluation = new CalculatorSuiteEvaluation(testCount = 5)

    private val tickScheduler: SteppedTickScheduler = new SteppedTickScheduler

    private val output: TimedWriter = new TimedWriter(tickScheduler)

    private val progressOutput: ProgressOutput = progressOutputTo(output, tickScheduler)

    progressOutput.start(evaluation.consolidation)
    tickScheduler.advance(2.seconds)
    evaluation.addTestClasses()
    tickScheduler.advance(ProgressOutput.shortestGap)

    private val testClassSeenAt: FiniteDuration = tickScheduler.now

    def advanceTo(time: FiniteDuration): Unit = tickScheduler.advance(testClassSeenAt + time - tickScheduler.now)

    def end(): Unit = progressOutput.end(evaluation.end())

    def writes: Seq[(FiniteDuration, String)] = output.writes.map((writtenAt, text) => (writtenAt - testClassSeenAt) -> text)
  }

  "Over a whole evaluation, progress output" - {
    "on a console that cannot redraw writes the first counts at once, then changed counts at least 10 seconds apart, and no final counts if human-readable output follows" in {
      val timeline = new Timeline((console, tickScheduler) =>
        new ProgressOutput(
          files = Nil,
          otherWriters = Seq(new CountsLines(console, interval = 10.seconds, () => tickScheduler.now, coloured = false, humanReadableOutputFollows = true)),
          progressLine = None,
          tickScheduler
        )
      )
      import timeline.*

      advanceTo(4.seconds)
      evaluation.startSuite()
      advanceTo(7.seconds)
      evaluation.succeedNextTest()
      advanceTo(35.seconds)
      evaluation.failNextTest()
      advanceTo(38.seconds)
      end()

      writes shouldBe Seq(
        (-2100).millis -> "Discovering Suites to run...",
        0.seconds -> "Suites: 0/1. Tests: 0/0+",
        10.seconds -> "Suites: 0/1. Tests: 1/5: 1 succeeded",
        35100.millis -> "Suites: 0/1. Tests: 2/5: 1 succeeded, 1 failed"
      )
    }

    "in a file writes the first counts at once, then changed counts at least 1 second apart, and the final counts as soon as the evaluation ends" in {
      val timeline = new Timeline((file, tickScheduler) =>
        new ProgressOutput(
          files = Seq(InMemoryProgressFile.writingCountsLinesTo(file, interval = 1.second, tickScheduler)),
          otherWriters = Nil,
          progressLine = None,
          tickScheduler
        )
      )
      import timeline.*

      advanceTo(400.millis)
      evaluation.startSuite()
      advanceTo(700.millis)
      evaluation.succeedNextTest()
      advanceTo(3500.millis)
      evaluation.failNextTest()
      advanceTo(3800.millis)
      end()

      writes shouldBe Seq(
        (-2100).millis -> "Discovering Suites to run...",
        0.seconds -> "Suites: 0/1. Tests: 0/0+",
        1.second -> "Suites: 0/1. Tests: 1/5: 1 succeeded",
        3600.millis -> "Suites: 0/1. Tests: 2/5: 1 succeeded, 1 failed",
        3800.millis -> "Suites: 1/1: 1 failed. Tests: 5/5: 4 succeeded, 1 failed"
      )
    }

    "in a terse file writes the characters of all results since the last tick in one write, and does not write if there is no new result" in {
      val timeline = new Timeline((file, tickScheduler) =>
        new ProgressOutput(files = Seq(InMemoryProgressFile.writingTerseProgressTo(file)), otherWriters = Nil, progressLine = None, tickScheduler)
      )
      import timeline.*

      evaluation.startSuite()
      evaluation.succeedNextTest()
      evaluation.succeedNextTest()
      advanceTo(100.millis)
      evaluation.failNextTest()
      advanceTo(200.millis)
      evaluation.killWorker()
      advanceTo(300.millis)
      end()

      writes shouldBe Seq(100.millis -> "..", 200.millis -> "F", 300.millis -> "AR")
    }
  }
}
