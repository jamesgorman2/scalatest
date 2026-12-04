package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Capture

@Capture
final class UncapturedOutputSpec extends AnyFreeSpec with should.Matchers with FixtureBuilds {

  private def withCapturedOutputFixture[A](test: CapturedOutputFixture => A): A =
    withFixtureBuild(FixtureName.capturedOutput)(build => test(CapturedOutputFixture(build)))

  "Output that the test command does not capture" - {
    "reaches Mill's console after its nested evaluation has returned, where it is the check's and the test command stops before the consolidation starts" in {
      val result = withCapturedOutputFixture { fixture =>
        fixture.checkWritesTheLineThenTheTestCommandStops("resolving core.test")
        fixture.runTestCommandOn("core.test")
      }

      withClue(result.debugString) {
        result.consoleLines.filter(_.endsWith("resolving core.test")) should have size 1
      }
    }

    "reaches Mill's stderr where Mill writes it to stderr for the test command before the consolidation starts" in {
      val result = withCapturedOutputFixture { fixture =>
        fixture.addInputThatMillWarnsAboutTheFirstTimeItSerializesTheValue()
        fixture.serializeTheInputFirstBeforeTheConsolidationStarts()
        fixture.runTestCommandOn("core.test")
      }

      withClue(result.debugString) {
        result.stderrLines.filter(_.contains("core.test.flakyInput")) should have size 1
      }
    }
  }
}
