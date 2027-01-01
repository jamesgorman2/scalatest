package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class HumanReadableWriterSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private def linesWrittenWith(outputFormattings: OutputFormatting*): HumanReadableLines =
    linesWrittenFrom(stateOfCalculatorSuiteWhoseAddsFailedAfter12Millis)(_.withFormatting(outputFormattings*))

  "The human-readable writer" when {

    "given `w`" should {
      "write the text it writes without `w`, with its ANSI escape sequences removed" in {
        val withoutColour = linesWrittenWith(OutputFormatting.WithoutColour)
        withoutColour.lines shouldBe linesWrittenWith().lines.map(_.replaceAll("\u001b\\[[0-9;]*m", ""))
        withoutColour.linesWithoutSummaryLine shouldBe Vector("[core.test]", "  CalculatorSuite:", "    - adds *** FAILED ***")
      }
    }

    "given `t`" should {
      "write what it writes without `t`" in {
        linesWrittenWith(OutputFormatting.Terse).lines shouldBe linesWrittenWith().lines
      }
    }
  }
}
