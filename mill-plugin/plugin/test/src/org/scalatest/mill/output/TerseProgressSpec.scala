package org.scalatest.mill.output

import org.scalatest.matchers.should
import org.scalatest.mill.CalculatorSuiteEvaluation
import org.scalatest.mill.RecordingWriter
import org.scalatest.wordspec.AnyWordSpec

final class TerseProgressSpec extends AnyWordSpec with should.Matchers {

  "Terse progress without a character" should {
    "not write a line ending, even if human-readable output follows" in {
      val file = new RecordingWriter
      val evaluation = new CalculatorSuiteEvaluation(testCount = 0)

      new TerseProgress(file, coloured = false, humanReadableOutputFollows = true).end(evaluation.end())

      file.text shouldBe empty
    }
  }
}
