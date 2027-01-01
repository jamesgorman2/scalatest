package org.scalatest.mill.arguments

import org.scalatest.matchers.should
import org.scalatest.mill.arguments.ConsolidationReporterArgument.ProgressAndHumanReadable
import org.scalatest.wordspec.AnyWordSpec

final class ConsoleOutputArgumentSpec extends AnyWordSpec with should.Matchers {

  "The default console output argument" should {
    "be -oHP" in {
      ConsoleOutputArgument.default shouldBe ConsoleOutputArgument(ProgressAndHumanReadable(Set.empty, Set.empty))
    }
  }
}
