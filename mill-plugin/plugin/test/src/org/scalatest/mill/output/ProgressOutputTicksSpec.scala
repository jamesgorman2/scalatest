package org.scalatest.mill.output

import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.CalculatorSuiteEvaluation
import org.scalatest.mill.InMemoryProgressFile
import org.scalatest.mill.SteppedTickScheduler
import org.scalatest.mill.TimedWriter
import scala.concurrent.duration.Duration
import scala.concurrent.duration.DurationInt
import scala.concurrent.duration.FiniteDuration

final class ProgressOutputTicksSpec extends AnyFreeSpec with should.Matchers {

  private val interval: FiniteDuration = 10.seconds

  private val finalCounts: String = "Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded"

  private final class Fixture(humanReadableOutputFollows: Boolean = false) {

    val evaluation: CalculatorSuiteEvaluation = new CalculatorSuiteEvaluation(testCount = 2)

    val tickScheduler: SteppedTickScheduler = new SteppedTickScheduler

    val firstOutput: TimedWriter = new TimedWriter(tickScheduler)

    val secondOutput: TimedWriter = new TimedWriter(tickScheduler)

    val progressOutput: ProgressOutput = new ProgressOutput(
      files = Nil,
      otherWriters = Seq(firstOutput, secondOutput).map(countsLinesOn),
      progressLine = None,
      tickScheduler
    )

    def countsLinesOn(output: TimedWriter): CountsLines =
      new CountsLines(output, interval, () => tickScheduler.now, coloured = false, humanReadableOutputFollows)

    def advanceToNextTick(): Unit = tickScheduler.advance(ProgressOutput.shortestGap)
  }

  private final class SlowToRead(consolidation: ConsolidatedTestResultStateBuilder, tickScheduler: SteppedTickScheduler)
      extends ConsolidatedTestResultStateBuilder {

    export consolidation.{state as _, *}

    var readTime: FiniteDuration = Duration.Zero

    var readsStartedAt: Seq[FiniteDuration] = Nil

    def state: ConsolidatedTestResultState = {
      readsStartedAt :+= tickScheduler.now
      tickScheduler.spend(readTime)
      consolidation.state
    }
  }

  "If a tick is slow," - {
    "the next tick starts after three times as long as the slow tick took" in {
      val fixture = new Fixture
      import fixture.*
      val consolidation = new SlowToRead(evaluation.consolidation, tickScheduler)
      progressOutput.start(consolidation)
      consolidation.readTime = 1.second
      consolidation.readsStartedAt = Nil

      tickScheduler.advance(8100.millis)

      consolidation.readsStartedAt shouldBe Seq(100.millis, 4100.millis, 8100.millis)
    }

    "its line and the next line are still at least the interval apart" in {
      val fixture = new Fixture
      import fixture.*
      val consolidation = new SlowToRead(evaluation.consolidation, tickScheduler)
      progressOutput.start(consolidation)
      evaluation.addTestClasses()
      consolidation.readTime = 2.seconds
      advanceToNextTick()
      consolidation.readTime = Duration.Zero
      evaluation.startSuite()
      tickScheduler.advance(interval * 2)

      val Seq(_, (slowLineAt, _), (nextLineAt, _)) = firstOutput.writes: @unchecked
      nextLineAt - slowLineAt shouldBe interval
    }
  }

  "If an output throws an error during a tick," - {
    "the ticks stop, the end still writes the final counts, and the error is kept" in {
      val fixture = new Fixture
      import fixture.*
      progressOutput.start(evaluation.consolidation)
      evaluation.addTestClasses()
      firstOutput.breakWith(new OutOfMemoryError("Java heap space"))
      advanceToNextTick()
      firstOutput.recover()

      tickScheduler.isTicking shouldBe false
      progressOutput.end(evaluation.end())
      firstOutput.texts.last shouldBe finalCounts
      the[OutOfMemoryError] thrownBy progressOutput.throwKeptError() should have message "Java heap space"
    }

    "and the end of the same output throws another, the other output still ends, and the first error is kept" in {
      val fixture = new Fixture
      import fixture.*
      progressOutput.start(evaluation.consolidation)
      evaluation.addTestClasses()
      firstOutput.breakWith(new OutOfMemoryError("Java heap space"))
      advanceToNextTick()
      firstOutput.breakWith(new IllegalStateException("the console is closed"))

      progressOutput.end(evaluation.end())

      secondOutput.texts.last shouldBe finalCounts
      the[OutOfMemoryError] thrownBy progressOutput.throwKeptError() should have message "Java heap space"
    }
  }

  "If only the end of one output throws an error, the other output still ends, and the error is kept" in {
    val fixture = new Fixture
    import fixture.*
    progressOutput.start(evaluation.consolidation)
    evaluation.addTestClasses()
    advanceToNextTick()
    firstOutput.breakWith(new IllegalStateException("the console is closed"))

    progressOutput.end(evaluation.end())

    secondOutput.texts.last shouldBe finalCounts
    the[IllegalStateException] thrownBy progressOutput.throwKeptError() should have message "the console is closed"
  }

  "If the console throws an error during a tick, a file already has the progress of that tick" in {
    val fixture = new Fixture
    import fixture.{progressOutput as _, *}
    val file = new TimedWriter(tickScheduler)
    val console = new TimedWriter(tickScheduler)
    val progressOutput = new ProgressOutput(
      files = Seq(InMemoryProgressFile.writingCountsLinesTo(file, interval, tickScheduler)),
      otherWriters = Seq(countsLinesOn(console)),
      progressLine = None,
      tickScheduler
    )
    progressOutput.start(evaluation.consolidation)
    evaluation.addTestClasses()
    console.breakWith(new IllegalStateException("the console is closed"))

    advanceToNextTick()

    file.texts.last shouldBe "Suites: 0/1. Tests: 0/0+"
  }

  "A tick after the consolidation has ended writes nothing" in {
    val fixture = new Fixture(humanReadableOutputFollows = true)
    import fixture.*
    progressOutput.start(evaluation.consolidation)
    evaluation.end()

    advanceToNextTick()

    firstOutput.texts shouldBe Seq("Discovering Suites to run...")
  }

  "The ticks stop" - {
    "when progress output ends" in {
      val fixture = new Fixture
      import fixture.*
      progressOutput.start(evaluation.consolidation)
      progressOutput.end(evaluation.end())

      tickScheduler.isTicking shouldBe false
    }

    "when progress output closes, and a tick that was waiting then writes nothing" in {
      val fixture = new Fixture
      import fixture.*
      progressOutput.start(evaluation.consolidation)
      evaluation.addTestClasses()
      progressOutput.close()

      tickScheduler.isTicking shouldBe false
      tickScheduler.runTickThatWasWaiting()
      firstOutput.texts shouldBe Seq("Discovering Suites to run...")
    }
  }

  "The ticks do not start if no output has progress output" in {
    val fixture = new Fixture
    new ProgressOutput(files = Nil, otherWriters = Nil, progressLine = None, fixture.tickScheduler).start(fixture.evaluation.consolidation)

    fixture.tickScheduler.isTicking shouldBe false
  }
}
