package org.scalatest.arguments

import org.scalatest.Assertion
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class QuotedValueListArgumentsSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  private final case class QuotedValueListArgument(
    flag:         String,
    description:  String,
    valueName:    String,
    argumentOf:   Arguments.Parsed => Option[Argument],
    argumentWith: Seq[String] => Argument
  ) {
    def valuesOf(arguments: String*): Option[Argument] = argumentOf(parsed(arguments*))

    def rendersArgsThatParseBack(values: String*): Assertion = {
      val argument = argumentWith(values)
      argumentOf(parsed(argument.args*)) shouldBe Some(argument)
    }
  }

  private val tagArguments = List(
    QuotedValueListArgument("-n", "tags-to-include", "tag", _.tagsToIncludeArgument, tags => TagsToIncludeArgument(tags.toSet)),
    QuotedValueListArgument("-l", "tags-to-exclude", "tag", _.tagsToExcludeArgument, tags => TagsToExcludeArgument(tags.toSet))
  )

  private val runpathArgument =
    QuotedValueListArgument("-R", "runpath", "runpath", _.runpathArgument, RunpathArgument(_))

  private val quotedValueListArguments = runpathArgument :: tagArguments

  "The tags-to-include argument, -n," when {
    "given tags separated by whitespace" should {
      "give each tag once" in {
        parsed("-n", "Slow Fast", "-n", "Slow").tagsToIncludeArgument.map(_.tags) shouldBe Some(Set("Slow", "Fast"))
      }
    }
  }

  quotedValueListArguments.foreach { quotedValueListArgument =>
    val flag = quotedValueListArgument.flag

    s"The ${quotedValueListArgument.description} argument, $flag," when {

      "given a value of one character" should {
        "give the value" in {
          quotedValueListArgument.valuesOf(flag, "a") shouldBe Some(quotedValueListArgument.argumentWith(Seq("a")))
        }
      }

      "given a value that begins with a dash" should {
        "give the value" in {
          quotedValueListArgument.valuesOf(flag, "-x") shouldBe Some(quotedValueListArgument.argumentWith(Seq("-x")))
        }
      }

      "given a value of spaces" should {
        "reject it" in {
          parse(flag, " ") shouldBe
            Arguments.Invalid(flag, Seq(" "), "The argument string must actually include some non-whitespace characters.")
        }
      }

      "given a value of whitespace other than spaces" should {
        "reject it" in {
          parse(flag, "\u2003") shouldBe
            Arguments.Invalid(flag, Seq("\u2003"), "The argument string must actually include some non-whitespace characters.")
        }
      }

      "given no value" should {
        "reject it as a missing value" in {
          parse(flag) shouldBe Arguments.Invalid(flag, Seq.empty, s"Missing ${quotedValueListArgument.valueName} argument")
        }
      }

      "given no value after an earlier occurrence" should {
        "reject it as a missing value" in {
          parse(flag, "a", flag) shouldBe Arguments.Invalid(flag, Seq.empty, s"Missing ${quotedValueListArgument.valueName} argument")
        }
      }

      "rendered" should {
        "parse back to the same argument" in {
          rendersArgsThatParseBack(flag, "first", flag, "second")
        }
      }

      "built with several values" should {
        "render the flag before each value" in {
          quotedValueListArgument.argumentWith(Seq("first", "second")).args shouldBe Seq(flag, "first", flag, "second")
        }

        "render args that parse back to the same argument" in {
          quotedValueListArgument.rendersArgsThatParseBack("first", "second", "third")
        }
      }

      "built with a value that holds a space" should {
        "render args that parse back to the same argument" in {
          quotedValueListArgument.rendersArgsThatParseBack("my value")
        }
      }

      "built with a value that holds a backslash before a space" should {
        "render args that parse back to the same argument" in {
          quotedValueListArgument.rendersArgsThatParseBack("my\\ value")
        }
      }

      "built with a value that holds a tab" should {
        "render args that parse back to the same argument" in {
          quotedValueListArgument.rendersArgsThatParseBack("my\tvalue")
        }
      }
    }
  }

  tagArguments.foreach { tagArgument =>
    val flag = tagArgument.flag

    s"The ${tagArgument.description} argument, $flag," when {
      "repeated" should {
        "keep every tag" in {
          tagArgument.valuesOf(flag, "first", flag, "second") shouldBe Some(tagArgument.argumentWith(Seq("first", "second")))
        }
      }
    }
  }

  "The runpath argument, -R," when {

    "given paths separated by spaces" should {
      "give each path, without the spaces around it" in {
        parsed("-R", "  target/classes  lib.jar ").runpathArgument.map(_.paths) shouldBe Some(Seq("target/classes", "lib.jar"))
      }
    }

    "given paths separated by a tab" should {
      "give each path" in {
        parsed("-R", "target/classes\tlib.jar").runpathArgument.map(_.paths) shouldBe Some(Seq("target/classes", "lib.jar"))
      }
    }

    "given a space escaped by a backslash" should {
      "keep the space in the path" in {
        parsed("-R", "my\\ dir\\ two lib.jar").runpathArgument.map(_.paths) shouldBe Some(Seq("my dir two", "lib.jar"))
      }
    }

    "given a Windows root directory before another path" should {
      "give the root directory as a path" in {
        parsed("-R", "c:\\ lib.jar").runpathArgument.map(_.paths) shouldBe Some(Seq("c:\\", "lib.jar"))
      }
    }

    "given a backslash on its own before another path" should {
      "give the backslash as a root directory" in {
        parsed("-R", "\\ lib.jar").runpathArgument.map(_.paths) shouldBe Some(Seq("\\", "lib.jar"))
      }
    }

    "given a value that ends in a backslash" should {
      "keep the backslash in the last path" in {
        parsed("-R", "target/classes dir\\").runpathArgument.map(_.paths) shouldBe Some(Seq("target/classes", "dir\\"))
      }
    }

    "repeated" should {
      "keep every path, in order" in {
        parsed("-R", "first", "-R", "second").runpathArgument.map(_.paths) shouldBe Some(Seq("first", "second"))
      }
    }

    "built with a Windows root directory" should {
      "render args that parse back to the same argument" in {
        runpathArgument.rendersArgsThatParseBack("c:\\", "lib.jar")
      }
    }

    "built with a path that ends in a backslash before another path" should {
      "render args that parse back to the same argument" in {
        runpathArgument.rendersArgsThatParseBack("a\\b\\", "c\\d\\")
      }
    }

    "given with characters written onto it" should {
      "not recognise it" in {
        parse("-Rx", "target/classes") shouldBe Arguments.Unrecognised("-Rx")
      }
    }
  }
}
