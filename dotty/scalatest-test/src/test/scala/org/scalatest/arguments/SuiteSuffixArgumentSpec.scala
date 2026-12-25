package org.scalatest.arguments

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class SuiteSuffixArgumentSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  "The suite suffix argument" when {

    "given a regular expression" should {
      "give the suffix" in {
        parsed("-q", "Spec|Suite").suiteSuffixArgument shouldBe Some(SuiteSuffixArgument(Seq("Spec|Suite")))
      }
    }

    "given a suffix that is not a regular expression" should {
      "reject it" in {
        parse("-q", "(") shouldBe Arguments.Invalid("-q", Seq("("), "Suffix must be a valid regular expression")
      }
    }

    "given no suffix" should {
      "reject it" in {
        parse("-q") shouldBe Arguments.Invalid("-q", Seq.empty, "Missing suffix argument")
      }
    }

    "repeated" should {
      "keep every suffix, in order" in {
        parsed("-q", "Spec", "-q", "Suite").suiteSuffixArgument shouldBe Some(SuiteSuffixArgument(Seq("Spec", "Suite")))
      }
    }

    "rendered" should {
      "parse back to the same argument" in {
        rendersArgsThatParseBack("-q", "Spec", "-q", "Suite")
      }
    }
  }
}
