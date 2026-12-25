package org.scalatest.arguments

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class ConfigMapEntryArgumentSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  "The config map entry argument" when {

    "given a key and a value of one character each" should {
      "give the entry" in {
        parsed("-Dk=v").configMapEntryArgument shouldBe Some(ConfigMapEntryArgument(Map("k" -> "v")))
      }
    }

    "given a value that contains an equals sign" should {
      "split the entry at the first equals sign" in {
        parsed("-Dkey=a=b").configMapEntryArgument shouldBe Some(ConfigMapEntryArgument(Map("key" -> "a=b")))
      }
    }

    "given no equals sign" should {
      "reject it" in {
        parse("-Dkey") shouldBe Arguments.Invalid("-D", Seq("key"), "A -D arg does not contain an equals sign.")
      }
    }

    "given no key" should {
      "reject it" in {
        parse("-D=value") shouldBe Arguments.Invalid("-D", Seq("=value"), "A spice arg does not have a key to the left of the equals sign.")
      }
    }

    "given no value" should {
      "reject it" in {
        parse("-Dkey=") shouldBe Arguments.Invalid("-D", Seq("key="), "A spice arg does not have a value to the right of the equals sign.")
      }
    }

    "repeated with different keys" should {
      "keep every entry" in {
        parsed("-Dfirst=1", "-Dsecond=2").configMapEntryArgument shouldBe
          Some(ConfigMapEntryArgument(Map("first" -> "1", "second" -> "2")))
      }
    }

    "repeated with one key" should {
      "keep the last value" in {
        parsed("-Dkey=first", "-Dkey=last").configMapEntryArgument shouldBe Some(ConfigMapEntryArgument(Map("key" -> "last")))
      }
    }

    "rendered" should {
      "parse back to the same argument" in {
        rendersArgsThatParseBack("-Da=1", "-Db=2", "-Dc=3", "-Dd=4", "-De=5=6")
      }
    }
  }
}
