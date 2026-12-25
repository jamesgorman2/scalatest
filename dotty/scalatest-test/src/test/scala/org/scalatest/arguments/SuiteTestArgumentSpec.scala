package org.scalatest.arguments

import org.scalatest.arguments.SuiteAndTestSelectionArgument.TestSelector
import org.scalatest.arguments.SuiteTestArgument.SuiteTest
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class SuiteTestArgumentSpec extends AnyWordSpec with Matchers {

  private def parse(arguments: String*): Arguments = ArgumentParser.default.overriddenBy(new SuiteTestArgument.Parser()).split(arguments)

  private def parsedAs(tests: SuiteTest*): Arguments = Arguments.Parsed(suiteTestArgument = Some(SuiteTestArgument(tests)))

  private final case class SelectorFlag(flag: String, valueName: String, selectorOf: String => TestSelector)

  private val selectorFlags = List(
    SelectorFlag("-t", "test name", TestSelector.Name.apply),
    SelectorFlag("-z", "test name substring", TestSelector.NameSubstring.apply)
  )

  selectorFlags.foreach { selectorFlag =>
    val flag = selectorFlag.flag

    s"The suite test argument with $flag" when {

      "given a value" should {
        "select that test of the suite" in {
          parse("--suite-test", "my.Spec", flag, "a test") shouldBe parsedAs(SuiteTest("my.Spec", selectorFlag.selectorOf("a test")))
        }
      }

      "given a value that begins with a dash" should {
        "take it as the value" in {
          parse("--suite-test", "my.Spec", flag, "-s") shouldBe parsedAs(SuiteTest("my.Spec", selectorFlag.selectorOf("-s")))
        }
      }

      "given an empty value" should {
        "take it as the value" in {
          parse("--suite-test", "my.Spec", flag, "") shouldBe parsedAs(SuiteTest("my.Spec", selectorFlag.selectorOf("")))
        }
      }

      "given no value" should {
        "reject it" in {
          parse("--suite-test", "my.Spec", flag) shouldBe Arguments.Invalid(
            "--suite-test",
            Seq("my.Spec", flag),
            s"argument --suite-test my.Spec $flag must be followed by a ${selectorFlag.valueName}"
          )
        }
      }
    }
  }

  "The default argument parser" when {

    "given the suite test argument" should {
      "return it as unrecognised" in {
        ArgumentParser.default.split(Seq("--suite-test", "my.Spec", "-t", "a test")) shouldBe Arguments.Unrecognised("--suite-test")
      }
    }
  }

  "The suite test argument" when {

    "repeated" should {
      "keep every test, in order" in {
        parse(
          "--suite-test", "my.FirstSpec", "-t", "first",
          "--suite-test", "my.SecondSpec", "-z", "second",
          "--suite-test", "my.FirstSpec", "-t", "third"
        ) shouldBe parsedAs(
          SuiteTest("my.FirstSpec", TestSelector.Name("first")),
          SuiteTest("my.SecondSpec", TestSelector.NameSubstring("second")),
          SuiteTest("my.FirstSpec", TestSelector.Name("third"))
        )
      }
    }

    "followed by another test selector" should {
      "select that test standalone" in {
        parse("--suite-test", "my.Spec", "-t", "a test", "-t", "standalone") shouldBe Arguments.Parsed(
          suiteAndTestSelectionArgument = Some(SuiteAndTestSelectionArgument(Seq(TestSelector.Name("standalone")), Seq.empty)),
          suiteTestArgument = Some(SuiteTestArgument(Seq(SuiteTest("my.Spec", TestSelector.Name("a test")))))
        )
      }
    }

    "given nothing" should {
      "reject it" in {
        parse("--suite-test") shouldBe
          Arguments.Invalid("--suite-test", Seq.empty, "argument --suite-test must be followed by a suite class name")
      }
    }

    "given a test selector and no suite class name" should {
      "reject it" in {
        parse("--suite-test", "-t", "a test") shouldBe
          Arguments.Invalid("--suite-test", Seq("-t"), "Expecting a suite class name to follow --suite-test, but got [-t]")
      }
    }

    "given a suite class name alone" should {
      "reject it" in {
        parse("--suite-test", "my.Spec") shouldBe
          Arguments.Invalid("--suite-test", Seq("my.Spec"), "argument --suite-test my.Spec must be followed by -t or -z")
      }
    }

    "given a suite class name followed by neither -t nor -z" should {
      "reject it" in {
        parse("--suite-test", "my.Spec", "-n", "Fast") shouldBe
          Arguments.Invalid("--suite-test", Seq("my.Spec", "-n"), "Expecting -t or -z to follow --suite-test my.Spec, but got [-n]")
      }
    }

    "rendered" should {
      "give the flag, the suite and the selector for each test" in {
        SuiteTestArgument(
          Seq(SuiteTest("my.FirstSpec", TestSelector.Name("a test")), SuiteTest("my.SecondSpec", TestSelector.NameSubstring("-x")))
        ).args shouldBe Seq("--suite-test", "my.FirstSpec", "-t", "a test", "--suite-test", "my.SecondSpec", "-z", "-x")
      }

      "parse back to the same record beside standalone tests and suites" in {
        val original = Arguments.Parsed(
          suiteAndTestSelectionArgument = Some(
            SuiteAndTestSelectionArgument(
              Seq(TestSelector.Name("standalone")),
              Seq(SuiteAndTestSelectionArgument.Suite("my.Spec", Seq(TestSelector.Name("of a suite")), Seq.empty))
            )
          ),
          suiteTestArgument = Some(
            SuiteTestArgument(Seq(SuiteTest("my.FirstSpec", TestSelector.Name("")), SuiteTest("my.SecondSpec", TestSelector.NameSubstring("-t"))))
          )
        )
        parse(original.args*) shouldBe original
      }
    }
  }
}
