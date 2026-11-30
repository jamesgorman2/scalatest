package org.scalatest.tools

import java.util.regex.Pattern

import org.scalactic.Prettifier
import org.scalatest.Resources
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class MasterRunnerSpec extends AnyWordSpec with Matchers {

  "MasterRunner.done" when {
    "no tests have run" should {
      "join the summary's lines with the platform line separator" in {
        val runner = new MasterRunner(Array("-oW"), Array.empty, null)

        val summaryLines = runner.done().split(Pattern.quote(Prettifier.lineSeparator)).toList

        summaryLines.tail shouldBe List(
          Resources.totalNumberOfTestsRun("0"),
          Resources.suiteSummary("0", "0"),
          Resources.testSummary("0", "0", "0", "0", "0"),
          Resources.noTestsWereExecuted
        )
      }
    }
  }
}
