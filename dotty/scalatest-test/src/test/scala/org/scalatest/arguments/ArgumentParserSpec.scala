package org.scalatest.arguments

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import scala.collection.immutable.ArraySeq

final class ArgumentParserSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  "The default argument parser" when {

    "given no arguments" should {
      "return an empty record" in {
        parse() shouldBe Arguments.Parsed()
      }
    }

    "given an argument no parser recognises" should {
      "return it as unrecognised" in {
        parse("-Q", "-x", "-Q") shouldBe Arguments.Unrecognised("-x")
      }
    }

    "given an invalid argument followed by an unrecognised one" should {
      "return the first failure" in {
        parse("-S", "x", "-x") shouldBe Arguments.Invalid("-S", Seq("x"), "-S must be followed by a number, but 'x' is not a number.")
      }
    }

    "given -c" should {
      "reject it, naming -P" in {
        parse("-c") shouldBe Arguments.Invalid(
          "-c",
          Seq.empty,
          "ERROR: -c has been deprecated for a very long time and is no longer supported, to prepare for reusing it for a " +
            "different purpose in the near future. Please change all uses of -c to -P."
        )
      }
    }

    "given -p" should {
      "reject it, naming -R" in {
        parse("-p", "target/classes") shouldBe Arguments.Invalid(
          "-p",
          Seq.empty,
          "ERROR: -p has been deprecated for a very long time and is no longer supported, to prepare for reusing it for a " +
            "different purpose in the near future. Please change all uses of -p to -R."
        )
      }
    }

    "given -r with reporter configuration written onto it" should {
      "reject it, naming -C" in {
        parse("-rD", "my.Reporter") shouldBe Arguments.Invalid(
          "-r",
          Seq.empty,
          "ERROR: -r has been deprecated for a very long time and is no longer supported, to prepare for reusing it for a " +
            "different purpose in the near future. Please change all uses of -r to -C."
        )
      }
    }

    "given arguments in a Seq that is not a List" should {
      val arguments = List("-s", "my.Spec", "-t", "a test", "-oD", "-n", "Fast", "-k", "localhost", "8080", "-PS4")

      "parse a Vector as it parses the List" in {
        val fromList = ArgumentParser.default.split(arguments)
        fromList shouldBe an[Arguments.Parsed]
        ArgumentParser.default.split(arguments.toVector) shouldBe fromList
      }

      "parse an ArraySeq as it parses the List" in {
        val fromList = ArgumentParser.default.split(arguments)
        fromList shouldBe an[Arguments.Parsed]
        ArgumentParser.default.split(ArraySeq.from(arguments)) shouldBe fromList
      }
    }

    "given a value for every argument" should {
      "render args that parse back to the same record" in {
        rendersArgsThatParseBack(
          "-y", "org.scalatest.FunSuite",
          "-PS4",
          "-Dkey=value",
          "-CN", "my.Reporter",
          "-fD", "out.txt",
          "-g",
          "-h", "target/html", "-Y", "style.css",
          "-K", "localhost", "8081",
          "-j", "my.JUnitSuite",
          "-u", "target/junit",
          "-m", "my.members",
          "-M", "memory.txt",
          "-R", "target/classes",
          "-S", "42",
          "-W", "60", "30",
          "-F", "2.5",
          "-Q",
          "-eW",
          "-oD",
          "-t", "a standalone test", "-s", "my.Spec", "-t", "a test", "-i", "1", "-z", "a substring",
          "-q", "Spec",
          "-l", "Slow",
          "-n", "Fast",
          "-b", "testng.xml",
          "-T", "5",
          "-A", "failed.txt",
          "-w", "my.wildcard",
          "-k", "localhost", "8080"
        )
      }
    }
  }

  "An argument parser" when {

    "without the parsers of some flags" should {
      "return each of those flags as unrecognised" in {
        val parser = ArgumentParser.default.without("--test-event-log", "-c")
        parser.split(List("--test-event-log", "events.log")) shouldBe Arguments.Unrecognised("--test-event-log")
        parser.split(List("-c")) shouldBe Arguments.Unrecognised("-c")
        parser.split(List("-oD", "-T", "5")) shouldBe ArgumentParser.default.split(List("-oD", "-T", "5"))
      }
    }

    "overridden by parsers that reject flags it parses" should {
      "reject each flag with the override's message, and parse the rest as before" in {
        val parser = ArgumentParser.default.overriddenBy(
          new UnsupportedFlagParser("-S", "No seed"),
          new UnsupportedFlagPrefixParser("-P", "No concurrency")
        )
        parser.split(List("-S", "1")) shouldBe Arguments.Invalid("-S", Seq.empty, "No seed")
        parser.split(List("-PS4")) shouldBe Arguments.Invalid("-P", Seq.empty, "No concurrency")
        parser.split(List("-oD", "-T", "5")) shouldBe ArgumentParser.default.split(List("-oD", "-T", "5"))
      }
    }

    "validated by a check on the whole record" should {
      val seedRequired = Arguments.Invalid("-S", Seq.empty, "No seed")
      val parser = ArgumentParser.default.validatedBy(arguments => Option.when(arguments.seedArgument.isEmpty)(seedRequired))

      "reject a record the check fails, once every argument is parsed" in {
        parser.split(List("-oD")) shouldBe seedRequired
        parser.split(List("-oD", "-x")) shouldBe Arguments.Unrecognised("-x")
      }

      "accept a record the check passes, wherever the arguments it needs stand" in {
        parser.split(List("-oD", "-S", "1")) shouldBe ArgumentParser.default.split(List("-oD", "-S", "1"))
      }

      "keep the check when overridden or without the parsers of some flags" in {
        parser.overriddenBy(new UnsupportedFlagParser("-T", "No timeout")).split(List("-oD")) shouldBe seedRequired
        parser.without("-T").split(List("-oD")) shouldBe seedRequired
      }
    }

    "given an argument that two of its parsers match" should {
      "take the parser listed first" in {
        val seedFirst = new ArgumentParser(new SeedArgument.Parser(), new DeprecatedFlagParser("-S", "-T"))
        val deprecatedFirst = new ArgumentParser(new DeprecatedFlagParser("-S", "-T"), new SeedArgument.Parser())

        seedFirst.split(List("-S", "1")) shouldBe Arguments.Parsed(seedArgument = Some(SeedArgument(1)))
        deprecatedFirst.split(List("-S", "1")) shouldBe an[Arguments.Invalid]
      }
    }
  }
}
