package org.scalatest.arguments

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class MemoryReporterArgumentSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  "The memory reporter argument" when {

    "given a file name of two characters" should {
      "give the file name" in {
        parsed("-M", "ab").memoryReporterArgument shouldBe Some(MemoryReporterArgument(Seq("ab")))
      }
    }

    "given a file name of one character" should {
      "reject it" in {
        parse("-M", "a") shouldBe Arguments.Invalid("-M", Seq("a"), "an arg String was less than 2 in length: List(-M, a)")
      }
    }

    "given no file name" should {
      "reject it" in {
        parse("-M") shouldBe Arguments.Invalid("-M", Seq.empty, "-M needs to be followed by a file name arg: ")
      }
    }

    "repeated" should {
      "keep every file name, in order" in {
        parsed("-M", "first.txt", "-M", "second.txt").memoryReporterArgument shouldBe
          Some(MemoryReporterArgument(Seq("first.txt", "second.txt")))
      }
    }

    "rendered" should {
      "parse back to the same argument" in {
        rendersArgsThatParseBack("-M", "first.txt", "-M", "second.txt")
      }
    }
  }
}
