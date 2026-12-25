package org.scalatest.mill.arguments

import org.scalatest.matchers.should
import org.scalatest.mill.arguments.ConsolidationReporterArgument.HumanReadable
import org.scalatest.wordspec.AnyWordSpec

final class ConsoleOutputArgumentSpec extends AnyWordSpec with should.Matchers {

  "The default console output argument" should {
    "be -oH" in {
      ConsoleOutputArgument.default shouldBe ConsoleOutputArgument(HumanReadable(Set.empty, Set.empty))
    }
  }
}
