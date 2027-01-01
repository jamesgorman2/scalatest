package org.scalatest.mill.output

import org.scalatest.matchers.should
import org.scalatest.mill.CalculatorSuiteEvaluation
import org.scalatest.mill.RecordingProgressLine
import org.scalatest.mill.RecordingWriter
import org.scalatest.wordspec.AnyWordSpec

final class RedrawnCountsSpec extends AnyWordSpec with should.Matchers {

  private final class Fixture(humanReadableOutputFollows: Boolean) {

    val evaluation: CalculatorSuiteEvaluation = new CalculatorSuiteEvaluation(testCount = 2)

    val progressLine: RecordingProgressLine = new RecordingProgressLine

    val stdout: RecordingWriter = new RecordingWriter

    val redrawnCounts: RedrawnCounts = new RedrawnCounts(progressLine, stdout, coloured = false, humanReadableOutputFollows)

    redrawnCounts.write(evaluation.consolidation.state)
  }

  "The writer of the progress line" should {
    "remove the line at its end, if human-readable output follows" in {
      val fixture = new Fixture(humanReadableOutputFollows = true)
      fixture.redrawnCounts.end(fixture.evaluation.end())
      fixture.progressLine.shownText shouldBe None
    }

    "leave the final counts to the human-readable output that follows" in {
      val fixture = new Fixture(humanReadableOutputFollows = true)
      fixture.redrawnCounts.end(fixture.evaluation.end())
      fixture.stdout.lines shouldBe empty
    }

    "remove the line at its end, if no human-readable output follows" in {
      val fixture = new Fixture(humanReadableOutputFollows = false)
      fixture.redrawnCounts.end(fixture.evaluation.end())
      fixture.progressLine.shownText shouldBe None
    }
  }
}
