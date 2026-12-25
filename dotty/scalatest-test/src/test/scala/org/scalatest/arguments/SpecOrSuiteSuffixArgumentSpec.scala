package org.scalatest.arguments

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class SpecOrSuiteSuffixArgumentSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  "The Spec-or-Suite suffix argument" when {

    "given" should {
      "be set" in {
        parsed("-Q").specOrSuiteSuffixArgument shouldBe Some(SpecOrSuiteSuffixArgument())
      }

      "take no value" in {
        parse("-Q", "Spec") shouldBe Arguments.Unrecognised("Spec")
      }
    }

    "repeated" should {
      "be set once" in {
        parsed("-Q", "-Q").args shouldBe Seq("-Q")
      }
    }

    "rendered" should {
      "parse back to the same argument" in {
        rendersArgsThatParseBack("-Q")
      }
    }
  }
}
