package org.scalatest.arguments

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class SingleNumberArgumentsSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  private def notANumberMessage(flag: String, value: String): String = s"$flag must be followed by a number, but '$value' is not a number."

  "The seed argument, -S," when {

    "given the largest Long" should {
      "give the seed" in {
        parsed("-S", "9223372036854775807").seedArgument shouldBe Some(SeedArgument(Long.MaxValue))
      }
    }

    "given a number above the largest Long" should {
      "reject it" in {
        parse("-S", "9223372036854775808") shouldBe
          Arguments.Invalid("-S", Seq("9223372036854775808"), notANumberMessage("-S", "9223372036854775808"))
      }
    }

    "given a number that is not whole" should {
      "reject it" in {
        parse("-S", "1.5") shouldBe Arguments.Invalid("-S", Seq("1.5"), notANumberMessage("-S", "1.5"))
      }
    }

    "given no number" should {
      "reject it" in {
        parse("-S") shouldBe Arguments.Invalid("-S", Seq.empty, "Last element must be a number, not a -S.")
      }
    }

    "repeated" should {
      "reject the repeat" in {
        parse("-S", "1", "-S", "2") shouldBe Arguments.Invalid("-S", Seq("2"), "Only one -S can be specified.")
      }
    }

    "rendered" should {
      "parse back to the same argument" in {
        rendersArgsThatParseBack("-S", "-42")
      }
    }
  }

  private final case class DoubleArgument(flag: String, description: String, numberOf: Arguments.Parsed => Option[Double])

  private val doubleArguments = List(
    DoubleArgument("-F", "span scale factor", _.spanScaleFactorArgument.map(_.factor)),
    DoubleArgument("-T", "test sorting reporter timeout", _.testSortingReporterTimeoutArgument.map(_.seconds))
  )

  doubleArguments.foreach { doubleArgument =>
    val flag = doubleArgument.flag

    s"The ${doubleArgument.description} argument, $flag," when {

      "given a number" should {
        "give the number" in {
          doubleArgument.numberOf(parsed(flag, "2.5")) shouldBe Some(2.5)
        }
      }

      "given a value that is not a number" should {
        "reject it" in {
          parse(flag, "fast") shouldBe Arguments.Invalid(flag, Seq("fast"), notANumberMessage(flag, "fast"))
        }
      }

      "given no number" should {
        "reject it" in {
          parse(flag) shouldBe Arguments.Invalid(flag, Seq.empty, s"Last element must be a number, not a $flag.")
        }
      }

      "repeated" should {
        "reject the repeat" in {
          parse(flag, "1", flag, "2") shouldBe Arguments.Invalid(flag, Seq("2"), s"Only one $flag can be specified.")
        }
      }

      "rendered" should {
        "parse back to the same argument" in {
          rendersArgsThatParseBack(flag, "1e-3")
        }
      }
    }
  }
}
