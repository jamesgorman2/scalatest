package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Capture

@Capture
final class UncapturedOutputSpec extends AnyFreeSpec with should.Matchers with CapturedOutputBuilds {

  "Output that scalatest/test does not capture" - {
    "reaches Mill's console outside any consolidated output, when the check wrote it and then found that scalatest/test cannot run the module" in {
      val result = withCapturedOutputFixture { fixture =>
        fixture.checkWritesTheLineThenFindsThatScalatestTestCannotRunTheModule("resolving core.test")
        fixture.runScalatestTestOn("core.test")
      }

      withClue(result.debugString) {
        result.consoleLinesOutsideHumanReadableOutput.filter(_.endsWith("resolving core.test")) should have size 1
      }
    }
  }
}
