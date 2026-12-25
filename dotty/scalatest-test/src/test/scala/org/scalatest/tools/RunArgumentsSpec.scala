package org.scalatest.tools

import java.io.File
import org.scalatest.arguments.ArgumentParser
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class RunArgumentsSpec extends AnyWordSpec with Matchers {

  private def runArguments(arguments: String*): RunArguments =
    RunArguments.parse(arguments.toArray, ArgumentParser.default, RunArguments.rejectUnrecognised)

  private def discovers(className: String, arguments: String*): Boolean =
    runArguments(arguments*).suffixPattern.forall(_.matcher(className).matches)

  private def htmlReporters(arguments: String*): List[HtmlReporterConfiguration] =
    runArguments(arguments*).reporterConfigurations.htmlReporterConfigurationList

  private def cssFileOf(reporter: HtmlReporterConfiguration): Option[File] = reporter.cssFileName.map(url => new File(url.toURI))

  // SuiteParam and NestedSuiteParam hold arrays, which compare by reference.
  private final case class SelectedTests(names: List[String], substrings: List[String])
  private final case class SelectedSuite(className: String, tests: SelectedTests, nestedSuites: List[(String, SelectedTests)])

  private val everyTest = SelectedTests(Nil, Nil)

  private def selectedSuites(arguments: String*): List[SelectedSuite] =
    runArguments(arguments*).suiteParams.map { suite =>
      SelectedSuite(
        suite.className,
        SelectedTests(suite.testNames.toList, suite.wildcardTestNames.toList),
        suite.nestedSuites.toList.map { nested =>
          nested.suiteId -> SelectedTests(nested.testNames.toList, nested.wildcardTestNames.toList)
        }
      )
    }

  "The concurrency configuration" when {

    "given no thread count" should {
      "leave the count to the runner, as 0" in {
        runArguments("-P").concurrentConfig shouldBe ConcurrentConfig(0, enableSuiteSortingReporter = false)
      }
    }

    "given a thread count" should {
      "hold that count" in {
        runArguments("-P4").concurrentConfig shouldBe ConcurrentConfig(4, enableSuiteSortingReporter = false)
      }
    }

    "asked for unbounded threads" should {
      "hold a negative count, distinct from no thread count" in {
        runArguments("-PC").concurrentConfig shouldBe ConcurrentConfig(-1, enableSuiteSortingReporter = false)
      }
    }

    "asked to sort suites" should {
      "enable the suite sorting reporter, whatever the thread count" in {
        runArguments("-PS").concurrentConfig shouldBe ConcurrentConfig(0, enableSuiteSortingReporter = true)
        runArguments("-PS4").concurrentConfig shouldBe ConcurrentConfig(4, enableSuiteSortingReporter = true)
        runArguments("-PSC").concurrentConfig shouldBe ConcurrentConfig(-1, enableSuiteSortingReporter = true)
      }
    }
  }

  "The slowpoke configuration" when {

    "given a delay and a period in seconds" should {
      "hold each in milliseconds" in {
        runArguments("-W", "60", "30").slowpokeConfig shouldBe Some(SlowpokeConfig(delayInMillis = 60000L, periodInMillis = 30000L))
      }
    }

    "given the largest delay and period" should {
      "hold them without overflow" in {
        runArguments("-W", "2147483647", "2147483647").slowpokeConfig shouldBe
          Some(SlowpokeConfig(delayInMillis = 2147483647000L, periodInMillis = 2147483647000L))
      }
    }
  }

  "The suffix pattern" when {

    "given no suffix" should {
      "be absent, so that every class is discovered" in {
        runArguments().suffixPattern shouldBe None
      }
    }

    "given a suffix" should {
      "match only the class names that end with it" in {
        discovers("my.FirstSpec", "-q", "Spec") shouldBe true
        discovers("my.SpecHelper", "-q", "Spec") shouldBe false
        discovers("my.FirstSuite", "-q", "Spec") shouldBe false
      }
    }

    "given several suffixes, together or apart" should {
      "match the class names that end with any of them" in {
        for (arguments <- List(List("-q", "Spec|Check"), List("-q", "Spec", "-q", "Check"))) {
          withClue(arguments) {
            discovers("my.FirstSpec", arguments*) shouldBe true
            discovers("my.FirstCheck", arguments*) shouldBe true
            discovers("my.SpecHelper", arguments*) shouldBe false
            discovers("my.CheckHelper", arguments*) shouldBe false
          }
        }
      }
    }

    "given the default suffixes" should {
      "match the class names that end with Spec or Suite" in {
        discovers("my.FirstSpec", "-Q") shouldBe true
        discovers("my.FirstSuite", "-Q") shouldBe true
        discovers("my.FirstCheck", "-Q") shouldBe false
      }
    }

    "given the default suffixes and another" should {
      "match the class names that end with any of them" in {
        for (className <- List("my.FirstSpec", "my.FirstSuite", "my.FirstCheck")) {
          withClue(className) {
            discovers(className, "-Q", "-q", "Check") shouldBe true
          }
        }
        discovers("my.CheckHelper", "-Q", "-q", "Check") shouldBe false
      }
    }
  }

  "The HTML reporter configurations" when {

    "given a CSS file by a relative path" should {
      "hold a URL of that file in the working directory" in {
        htmlReporters("-h", "target/html", "-Y", "my styles/style.css").map(cssFileOf) shouldBe
          List(Some(new File("my styles/style.css").getAbsoluteFile))
      }
    }

    "given several reporters" should {
      "keep each directory with its own CSS file and parameters" in {
        val reporters = htmlReporters("-hD", "first", "-h", "second", "-Y", "style.css")
        reporters.map(_.directory) shouldBe List("first", "second")
        reporters.map(_.configSet) shouldBe List(Set(PresentAllDurations), Set.empty)
        reporters.map(cssFileOf) shouldBe List(None, Some(new File("style.css").getAbsoluteFile))
      }
    }
  }

  "The suite parameters" when {

    "given suites with no tests" should {
      "select every test of each suite, in order" in {
        selectedSuites("-s", "my.FirstSpec", "-s", "my.SecondSpec") shouldBe List(
          SelectedSuite("my.FirstSpec", everyTest, Nil),
          SelectedSuite("my.SecondSpec", everyTest, Nil)
        )
      }
    }

    "given test names and substrings after a suite" should {
      "separate the names from the substrings, for that suite alone" in {
        selectedSuites("-s", "my.FirstSpec", "-t", "one", "-z", "part", "-t", "two", "-z", "piece", "-s", "my.SecondSpec") shouldBe List(
          SelectedSuite("my.FirstSpec", SelectedTests(List("one", "two"), List("part", "piece")), Nil),
          SelectedSuite("my.SecondSpec", everyTest, Nil)
        )
      }
    }

    "given nested suites" should {
      "keep each one's tests apart from the others' and from the enclosing suite's" in {
        selectedSuites("-s", "my.Spec", "-t", "outer", "-i", "first", "-t", "one", "-z", "part", "-i", "second") shouldBe List(
          SelectedSuite(
            "my.Spec",
            SelectedTests(List("outer"), Nil),
            List("first" -> SelectedTests(List("one"), List("part")), "second" -> everyTest)
          )
        )
      }
    }

    "given test names and substrings before any suite" should {
      "leave them out, as test specs for the whole run" in {
        val arguments = Seq("-t", "one", "-z", "part", "-s", "my.Spec")
        selectedSuites(arguments*) shouldBe List(SelectedSuite("my.Spec", everyTest, Nil))
        runArguments(arguments*).testSpecs shouldBe List(TestSpec("one", isSubstring = false), TestSpec("part", isSubstring = true))
      }
    }
  }

  "The tag filters" when {

    "given tags to include and to exclude" should {
      "keep the two apart" in {
        val arguments = runArguments("-s", "my.Spec", "-n", "Fast Db", "-l", "Slow")
        arguments.tagsToInclude shouldBe Set("Fast", "Db")
        arguments.tagsToExclude shouldBe Set("Slow")
      }
    }
  }
}
