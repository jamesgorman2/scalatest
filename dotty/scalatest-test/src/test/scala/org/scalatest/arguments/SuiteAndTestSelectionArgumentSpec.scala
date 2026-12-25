package org.scalatest.arguments

import org.scalatest.arguments.SuiteAndTestSelectionArgument.{ NestedSuite, Suite, TestSelector }
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class SuiteAndTestSelectionArgumentSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  private def selectionOf(arguments: String*): Option[SuiteAndTestSelectionArgument] = parsed(arguments*).suiteAndTestSelectionArgument

  private def suite(name: String, tests: Seq[TestSelector] = Seq.empty, nestedSuites: Seq[NestedSuite] = Seq.empty): Suite =
    Suite(name, tests, nestedSuites)

  private def suitesOnly(suites: Suite*): Option[SuiteAndTestSelectionArgument] = Some(SuiteAndTestSelectionArgument(Seq.empty, suites))

  "The suite argument, -s," when {

    "given a name" should {
      "select the suite" in {
        selectionOf("-s", "my.Spec") shouldBe suitesOnly(suite("my.Spec"))
      }
    }

    "given a name that begins with a dash" should {
      "reject it" in {
        parse("-s", "-x") shouldBe Arguments.Invalid("-s", Seq("-x"), "Expecting a name to follow -s, but got [-x]")
      }
    }

    "given no name" should {
      "reject it" in {
        parse("-s") shouldBe Arguments.Invalid("-s", Seq.empty, "argument -s must be followed by a name")
      }
    }

    "repeated" should {
      "keep every suite, in order" in {
        selectionOf("-s", "my.FirstSpec", "-s", "my.SecondSpec") shouldBe suitesOnly(suite("my.FirstSpec"), suite("my.SecondSpec"))
      }
    }
  }

  "The nested suite argument, -i," when {

    "given after a suite" should {
      "add the nested suite to that suite" in {
        selectionOf("-s", "my.Spec", "-i", "1") shouldBe suitesOnly(suite("my.Spec", nestedSuites = Seq(NestedSuite("1", Seq.empty))))
      }
    }

    "given after several suites" should {
      "add the nested suite to the last suite" in {
        selectionOf("-s", "my.FirstSpec", "-s", "my.SecondSpec", "-i", "1") shouldBe suitesOnly(
          suite("my.FirstSpec"),
          suite("my.SecondSpec", nestedSuites = Seq(NestedSuite("1", Seq.empty)))
        )
      }
    }

    "given before any suite" should {
      "reject it" in {
        parse("-i", "1", "-s", "my.Spec") shouldBe Arguments.Invalid("-i", Seq("1"), "-i argument must follow a -s")
      }
    }

    "given after a suite with no id" should {
      "reject it" in {
        parse("-s", "my.Spec", "-i") shouldBe Arguments.Invalid("-i", Seq.empty, "Missing suite id argument")
      }
    }
  }

  private final case class TestSelectorArgument(flag: String, valueName: String, selectorOf: String => TestSelector)

  private val testSelectorArguments = List(
    TestSelectorArgument("-t", "test name", TestSelector.Name.apply),
    TestSelectorArgument("-z", "test name substring", TestSelector.NameSubstring.apply)
  )

  testSelectorArguments.foreach { selectorArgument =>
    val flag = selectorArgument.flag
    val selector = selectorArgument.selectorOf

    s"The test selector argument, $flag," when {

      "given before any suite" should {
        "select the test standalone" in {
          selectionOf(flag, "a test", "-s", "my.Spec") shouldBe
            Some(SuiteAndTestSelectionArgument(Seq(selector("a test")), Seq(suite("my.Spec"))))
        }
      }

      "given after several suites" should {
        "add the test to the last suite" in {
          selectionOf("-s", "my.FirstSpec", "-s", "my.SecondSpec", flag, "a test") shouldBe
            suitesOnly(suite("my.FirstSpec"), suite("my.SecondSpec", tests = Seq(selector("a test"))))
        }
      }

      "given after nested suites of the last suite" should {
        "add the test to the last nested suite" in {
          selectionOf("-s", "my.Spec", "-i", "1", "-i", "2", flag, "a test") shouldBe suitesOnly(
            suite("my.Spec", nestedSuites = Seq(NestedSuite("1", Seq.empty), NestedSuite("2", Seq(selector("a test")))))
          )
        }
      }

      "given after a suite that follows a suite with a nested suite" should {
        "add the test to the last suite" in {
          selectionOf("-s", "my.FirstSpec", "-i", "1", "-s", "my.SecondSpec", flag, "a test") shouldBe suitesOnly(
            suite("my.FirstSpec", nestedSuites = Seq(NestedSuite("1", Seq.empty))),
            suite("my.SecondSpec", tests = Seq(selector("a test")))
          )
        }
      }

      "given after a suite, with another flag between them" should {
        "add the test to the suite" in {
          val arguments = parsed("-s", "my.Spec", "-n", "Fast", flag, "a test")
          arguments.suiteAndTestSelectionArgument shouldBe suitesOnly(suite("my.Spec", tests = Seq(selector("a test"))))
          arguments.tagsToIncludeArgument shouldBe Some(TagsToIncludeArgument(Set("Fast")))
        }
      }

      "given after a suite, with a value that begins with a dash" should {
        "add the test to the suite" in {
          selectionOf("-s", "my.Spec", flag, "-x") shouldBe suitesOnly(suite("my.Spec", tests = Seq(selector("-x"))))
        }
      }

      "given before any suite, with a value that begins with a dash" should {
        "reject it" in {
          parse(flag, "-x") shouldBe Arguments.Invalid(flag, Seq("-x"), s"Expecting a name to follow $flag, but got [-x]")
        }
      }

      "given before any suite, with no value" should {
        "reject it" in {
          parse(flag) shouldBe Arguments.Invalid(flag, Seq.empty, s"argument $flag must be followed by a name")
        }
      }

      "given after a suite, with no value" should {
        "reject it" in {
          parse("-s", "my.Spec", flag) shouldBe Arguments.Invalid(flag, Seq.empty, s"Missing ${selectorArgument.valueName} argument")
        }
      }

      "repeated" should {
        "keep every test, in order" in {
          selectionOf(flag, "first", flag, "second") shouldBe
            Some(SuiteAndTestSelectionArgument(Seq(selector("first"), selector("second")), Seq.empty))
        }
      }
    }
  }

  "The suite and test selection" when {

    "given a test added to a suite before a nested suite" should {
      "keep the test on the suite" in {
        selectionOf("-s", "my.Spec", "-t", "a test", "-i", "1") shouldBe
          suitesOnly(suite("my.Spec", tests = Seq(TestSelector.Name("a test")), nestedSuites = Seq(NestedSuite("1", Seq.empty))))
      }
    }

    "rendered" should {
      "parse back to the same selection" in {
        rendersArgsThatParseBack(
          "-t", "standalone", "-z", "stand",
          "-s", "my.FirstSpec", "-t", "first", "-i", "1", "-z", "nested", "-i", "2",
          "-n", "Fast",
          "-s", "my.SecondSpec", "-z", "second"
        )
      }
    }
  }

  "Test selector parsers that do not check standalone names" when {

    "given values that begin with a dash before any suite" should {
      "select the tests standalone" in {
        val parser = new ArgumentParser(
          new SuiteAndTestSelectionArgument.TestNameParser(checksStandaloneName = false),
          new SuiteAndTestSelectionArgument.TestNameSubstringParser(checksStandaloneName = false)
        )
        parser.split(List("-t", "-x", "-z", "-y")) shouldBe Arguments.Parsed(
          suiteAndTestSelectionArgument =
            Some(SuiteAndTestSelectionArgument(Seq(TestSelector.Name("-x"), TestSelector.NameSubstring("-y")), Seq.empty))
        )
      }
    }
  }
}
