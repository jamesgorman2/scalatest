package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Capture

@Capture
final class UncapturedOutputSpec extends AnyFreeSpec with should.Matchers with CapturedOutputBuilds {

  "Output that scalatest/test does not capture" - {
    "reaches Mill's console when the check wrote it and scalatest/test stopped before the consolidation started" in {
      val result = withCapturedOutputFixture { fixture =>
        fixture.checkWritesTheLineThenScalatestTestStops("resolving core.test")
        fixture.runScalatestTestOn("core.test")
      }

      withClue(result.debugString) {
        result.consoleLines.filter(_.endsWith("resolving core.test")) should have size 1
      }
    }

    "reaches Mill's stderr when Mill writes it for scalatest/test before the consolidation starts" in {
      val result = withCapturedOutputFixture { fixture =>
        fixture.addInputThatMillWarnsAboutTheFirstTimeItSerializesTheValue()
        fixture.serializeTheInputFirstBeforeTheConsolidationStarts()
        fixture.runScalatestTestOn("core.test")
      }

      withClue(result.debugString) {
        result.stderrLines.filter(_.contains("core.test.flakyInput")) should have size 1
      }
    }
  }
}
