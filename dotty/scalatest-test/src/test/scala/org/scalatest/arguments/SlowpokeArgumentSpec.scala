package org.scalatest.arguments

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class SlowpokeArgumentSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  "The slowpoke argument" when {

    "given the largest Int as the delay, and a period" should {
      "give the delay and the period" in {
        parsed("-W", "2147483647", "30").slowpokeArgument shouldBe Some(SlowpokeArgument(Int.MaxValue, 30))
      }
    }

    "given a delay above the largest Int" should {
      "reject it" in {
        parse("-W", "2147483648", "30") shouldBe Arguments.Invalid(
          "-W",
          Seq("2147483648"),
          "-W must be followed by a valid integer specifying the delay, but got: 2147483648"
        )
      }
    }

    "given a period that is not an integer" should {
      "reject it" in {
        parse("-W", "60", "soon") shouldBe Arguments.Invalid(
          "-W",
          Seq("60", "soon"),
          "-W must be followed by two valid integers, the second specifying the period, but got: soon"
        )
      }
    }

    "given a delay and no period" should {
      "reject it" in {
        parse("-W", "60") shouldBe
          Arguments.Invalid("-W", Seq("60"), "-W must be followed by two valid integers, the second specifying the period")
      }
    }

    "given no delay" should {
      "reject it" in {
        parse("-W") shouldBe Arguments.Invalid("-W", Seq.empty, "-W must be followed by a valid integer specifying the delay")
      }
    }

    "repeated" should {
      "keep the first" in {
        parsed("-W", "60", "30", "-W", "1", "2").slowpokeArgument shouldBe Some(SlowpokeArgument(60, 30))
      }
    }

    "rendered" should {
      "parse back to the same argument" in {
        rendersArgsThatParseBack("-W", "-60", "30")
      }
    }
  }
}
