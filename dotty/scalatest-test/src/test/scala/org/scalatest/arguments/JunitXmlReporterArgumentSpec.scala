package org.scalatest.arguments

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class JunitXmlReporterArgumentSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  "The JUnit XML reporter argument" when {

    "given a directory" should {
      "give the directory" in {
        parsed("-u", "target/junit").junitXmlReporterArgument shouldBe Some(JunitXmlReporterArgument(Seq("target/junit")))
      }
    }

    "given a directory that begins with a dash" should {
      "give the directory" in {
        parsed("-u", "-x").junitXmlReporterArgument shouldBe Some(JunitXmlReporterArgument(Seq("-x")))
      }
    }

    "given no directory" should {
      "reject it" in {
        parse("-u") shouldBe Arguments.Invalid("-u", Seq.empty, "-u needs to be followed by a directory name arg: ")
      }
    }

    "repeated" should {
      "keep every directory, in order" in {
        parsed("-u", "first", "-u", "second").junitXmlReporterArgument shouldBe Some(JunitXmlReporterArgument(Seq("first", "second")))
      }
    }

    "rendered" should {
      "parse back to the same argument" in {
        rendersArgsThatParseBack("-u", "first", "-u", "second")
      }
    }
  }
}
