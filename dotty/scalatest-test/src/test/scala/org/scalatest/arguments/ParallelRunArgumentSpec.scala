package org.scalatest.arguments

import org.scalatest.arguments.ParallelRunArgument.ThreadCount
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class ParallelRunArgumentSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  private val notPositiveMessage = "-P with negative or zero thread number is invalid, please pass in a positive thread number instead."

  private def parallelRunArgumentOf(arguments: String*): Option[ParallelRunArgument] = parsed(arguments*).parallelRunArgument

  "The parallel run argument" when {

    "given alone" should {
      "neither sort suites nor set a thread count" in {
        parallelRunArgumentOf("-P") shouldBe Some(ParallelRunArgument(sortsSuites = false, ThreadCount.Default))
      }
    }

    "given S" should {
      "sort suites with the default thread count" in {
        parallelRunArgumentOf("-PS") shouldBe Some(ParallelRunArgument(sortsSuites = true, ThreadCount.Default))
      }
    }

    "given C" should {
      "run unbounded without sorting suites" in {
        parallelRunArgumentOf("-PC") shouldBe Some(ParallelRunArgument(sortsSuites = false, ThreadCount.Unbounded))
      }
    }

    "given S and C in either order" should {
      "sort suites and run unbounded" in {
        for (argument <- Seq("-PSC", "-PCS")) {
          parallelRunArgumentOf(argument) shouldBe Some(ParallelRunArgument(sortsSuites = true, ThreadCount.Unbounded))
        }
      }
    }

    "given one thread" should {
      "run one thread without sorting suites" in {
        parallelRunArgumentOf("-P1") shouldBe Some(ParallelRunArgument(sortsSuites = false, ThreadCount.Fixed(1)))
      }
    }

    "given S and one thread" should {
      "sort suites and run one thread" in {
        parallelRunArgumentOf("-PS1") shouldBe Some(ParallelRunArgument(sortsSuites = true, ThreadCount.Fixed(1)))
      }
    }

    "given the largest Int as the thread count" should {
      "run that many threads" in {
        parallelRunArgumentOf("-P2147483647") shouldBe Some(ParallelRunArgument(sortsSuites = false, ThreadCount.Fixed(Int.MaxValue)))
      }
    }

    "given a thread count above the largest Int" should {
      "reject it" in {
        parse("-P2147483648") shouldBe Arguments.Invalid("-P", Seq("2147483648"), "Thread count is too large")
      }
    }

    "given zero threads" should {
      "reject it" in {
        parse("-P0") shouldBe Arguments.Invalid("-P", Seq("0"), notPositiveMessage)
      }
    }

    "given S and a negative thread count" should {
      "reject it" in {
        parse("-PS-1") shouldBe Arguments.Invalid("-P", Seq("S-1"), notPositiveMessage)
      }
    }

    "given characters that are neither S, C nor a thread count" should {
      "neither sort suites nor set a thread count, as when given alone" in {
        for (argument <- Seq("-PSC4", "-Pfoo")) {
          parallelRunArgumentOf(argument) shouldBe parallelRunArgumentOf("-P")
        }
      }
    }

    "repeated" should {
      "take a later value in place of one that neither sorts suites nor sets a thread count" in {
        parallelRunArgumentOf("-P", "-P4") shouldBe Some(ParallelRunArgument(sortsSuites = false, ThreadCount.Fixed(4)))
        parallelRunArgumentOf("-Pfoo", "-PS") shouldBe Some(ParallelRunArgument(sortsSuites = true, ThreadCount.Default))
        parallelRunArgumentOf("-P", "-Pfoo", "-PC") shouldBe Some(ParallelRunArgument(sortsSuites = false, ThreadCount.Unbounded))
      }

      "keep a value that sorts suites or sets a thread count" in {
        parallelRunArgumentOf("-PS", "-P4") shouldBe Some(ParallelRunArgument(sortsSuites = true, ThreadCount.Default))
        parallelRunArgumentOf("-P4", "-PS") shouldBe Some(ParallelRunArgument(sortsSuites = false, ThreadCount.Fixed(4)))
        parallelRunArgumentOf("-PC", "-P2") shouldBe Some(ParallelRunArgument(sortsSuites = false, ThreadCount.Unbounded))
        parallelRunArgumentOf("-P4", "-P") shouldBe Some(ParallelRunArgument(sortsSuites = false, ThreadCount.Fixed(4)))
      }
    }

    "rendered" should {
      "give one argument for the value it holds" in {
        parsed("-P", "-PS4", "-P2").args shouldBe Seq("-PS4")
      }

      "parse back to the same argument" in {
        for (argument <- Seq("-P", "-PS", "-PCS", "-PS4", "-PC", "-P4", "-PSC4")) {
          rendersArgsThatParseBack(argument)
        }
      }
    }
  }
}
