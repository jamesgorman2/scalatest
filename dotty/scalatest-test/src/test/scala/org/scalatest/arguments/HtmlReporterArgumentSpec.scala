package org.scalatest.arguments

import org.scalatest.arguments.HtmlReporterArgument.Reporter
import org.scalactic.Prettifier
import org.scalatest.matchers.should.Matchers
import org.scalatest.tools.{ FilterTestStarting, PresentAllDurations }
import org.scalatest.wordspec.AnyWordSpec

final class HtmlReporterArgumentSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  "The HTML reporter argument" when {

    "given a directory of two characters" should {
      "give the directory with no CSS file" in {
        parsed("-h", "ab").htmlReporterArgument shouldBe Some(HtmlReporterArgument(Seq(Reporter(Seq.empty, "ab", None))))
      }
    }

    "given configuration and a directory" should {
      "give its parameters and the directory" in {
        parsed("-hDN", "target/html").htmlReporterArgument shouldBe
          Some(HtmlReporterArgument(Seq(Reporter(Seq(PresentAllDurations, FilterTestStarting), "target/html", None))))
      }
    }

    "given a character that is not a configuration character" should {
      "reject it, naming the argument" in {
        val lineSeparator = Prettifier.lineSeparator
        parse("-hq", "target/html") shouldBe Arguments.Invalid(
          "-h",
          Seq("q"),
          s"Invalid configuration option: q${lineSeparator}Problem arg: -hq$lineSeparator"
        )
      }
    }

    "given configuration and a directory of one character" should {
      "reject it, naming the configuration" in {
        parse("-hD", "d") shouldBe Arguments.Invalid("-h", Seq("d"), "an arg String was less than 2 in length: List(-hD, d)")
      }
    }

    "given a directory and a CSS file of two characters" should {
      "give the directory and the CSS file" in {
        parsed("-h", "target/html", "-Y", "ab").htmlReporterArgument shouldBe
          Some(HtmlReporterArgument(Seq(Reporter(Seq.empty, "target/html", Some("ab")))))
      }
    }

    "given no directory" should {
      "reject it" in {
        parse("-h") shouldBe Arguments.Invalid("-h", Seq.empty, "-h needs to be followed by a directory name arg: ")
      }
    }

    "given a directory of one character" should {
      "reject it" in {
        parse("-h", "d") shouldBe Arguments.Invalid("-h", Seq("d"), "an arg String was less than 2 in length: List(-h, d)")
      }
    }

    "given a directory of one character and a CSS file" should {
      "reject it" in {
        parse("-h", "d", "-Y", "style.css") shouldBe Arguments.Invalid(
          "-h",
          Seq("d", "-Y", "style.css"),
          "an arg String was less than 2 in length: List(-h, d, -Y, style.css)"
        )
      }
    }

    "given a directory and -Y with no CSS file" should {
      "reject it" in {
        parse("-h", "target/html", "-Y") shouldBe
          Arguments.Invalid("-h", Seq("target/html", "-Y"), "-Y needs to be followed by a file name arg: ")
      }
    }

    "given a directory and a CSS file of one character" should {
      "reject it" in {
        parse("-h", "target/html", "-Y", "c") shouldBe Arguments.Invalid(
          "-h",
          Seq("target/html", "-Y", "c"),
          "an arg String was less than 2 in length: List(-h, target/html, -Y, c)"
        )
      }
    }

    "repeated" should {
      "keep every reporter, in order" in {
        parsed("-h", "first", "-Y", "style.css", "-h", "second").htmlReporterArgument shouldBe Some(
          HtmlReporterArgument(Seq(Reporter(Seq.empty, "first", Some("style.css")), Reporter(Seq.empty, "second", None)))
        )
      }
    }

    "rendered" should {
      "parse back to the same argument" in {
        rendersArgsThatParseBack("-hD", "first", "-Y", "style.css", "-h", "second")
      }
    }
  }
}
