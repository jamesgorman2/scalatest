package org.scalatest.tools

import java.util.regex.Pattern

import org.scalactic.Prettifier
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class MasterRunnerSpec extends AnyWordSpec with Matchers {

  "MasterRunner.done" when {
    "no tests have run" should {
      "join the summary's lines with the platform line separator" in {
        val runner = new MasterRunner(Array("-oW"), Array.empty, new ClassLoader() {})

        val summary = runner.done()

        summary.split(Pattern.quote(Prettifier.lineSeparator)) should have length summary.linesIterator.length
      }
    }
  }
}
