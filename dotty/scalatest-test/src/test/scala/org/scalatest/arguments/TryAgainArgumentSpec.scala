package org.scalatest.arguments

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class TryAgainArgumentSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  "The try-again argument" when {

    "given a file name" should {
      "give the file name" in {
        parsed("-A", "failed.txt").tryAgainArgument shouldBe Some(TryAgainArgument(Seq("failed.txt")))
      }
    }

    "given a file name that begins with a dash" should {
      "give the file name" in {
        parsed("-A", "-x").tryAgainArgument shouldBe Some(TryAgainArgument(Seq("-x")))
      }
    }

    "given no file name" should {
      "reject it" in {
        parse("-A") shouldBe Arguments.Invalid("-A", Seq.empty, "-A argument must be followed by a file name")
      }
    }

    "repeated" should {
      "keep every file name, in order" in {
        parsed("-A", "first.txt", "-A", "second.txt").tryAgainArgument shouldBe Some(TryAgainArgument(Seq("first.txt", "second.txt")))
      }
    }

    "rendered" should {
      "parse back to the same argument" in {
        rendersArgsThatParseBack("-A", "first.txt", "-A", "second.txt")
      }
    }
  }
}
