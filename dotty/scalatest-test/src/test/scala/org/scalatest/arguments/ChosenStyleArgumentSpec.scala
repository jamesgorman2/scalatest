package org.scalatest.arguments

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class ChosenStyleArgumentSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  "The chosen style argument" when {

    "given a style" should {
      "give the style" in {
        parsed("-y", "org.scalatest.FunSuite").chosenStyleArgument shouldBe Some(ChosenStyleArgument(Seq("org.scalatest.FunSuite")))
      }
    }

    "given a style that begins with a dash" should {
      "give the style" in {
        parsed("-y", "-x").chosenStyleArgument shouldBe Some(ChosenStyleArgument(Seq("-x")))
      }
    }

    "given no style" should {
      "reject it" in {
        parse("-y") shouldBe Arguments.Invalid("-y", Seq.empty, "Last element must be a style name, not a -y.")
      }
    }

    "repeated" should {
      "keep every style, in order" in {
        parsed("-y", "org.scalatest.FunSuite", "-y", "org.scalatest.FunSpec").chosenStyleArgument shouldBe
          Some(ChosenStyleArgument(Seq("org.scalatest.FunSuite", "org.scalatest.FunSpec")))
      }
    }

    "rendered" should {
      "parse back to the same argument" in {
        rendersArgsThatParseBack("-y", "org.scalatest.FunSuite", "-y", "org.scalatest.FunSpec")
      }
    }
  }
}
