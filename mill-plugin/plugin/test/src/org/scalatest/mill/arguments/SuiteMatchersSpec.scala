package org.scalatest.mill.arguments

import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.mill.ParsedScalaTestArguments
import org.scalatest.wordspec.AnyWordSpec

final class SuiteMatchersSpec extends AnyWordSpec with should.Matchers {

  private val alpha: TestClassName = TestClassName("samples.Alpha")

  private val beta: TestClassName = TestClassName("samples.Beta")

  private val gamma: TestClassName = TestClassName("samples.Gamma")

  private val none: SuiteMatchers = SuiteMatchers(Nil)

  private def suites(classNames: String*): SuiteMatchers = SuiteMatchers(classNames.map(SuiteMatcher.Suite(_, TestMatchers.none)))

  private val pushes: TestMatchers = TestMatchers(Seq(TestMatcher.Name("pushes")))

  private val adds: TestMatchers = TestMatchers(Seq(TestMatcher.NameSubstring("adds")))

  private val alphaPushes: SuiteMatcher = SuiteMatcher.Suite("samples.Alpha", pushes)

  "Suite matchers" when {
    "read from test arguments" should {
      "contain each -w, -m and -s, and no other argument" in {
        val arguments = ParsedScalaTestArguments.ofScalatestCommand("-z", "adds", "-s", "samples.Alpha", "-w", "samples", "-n", "samples.Fast", "-m", "other")
        SuiteMatchers.from(arguments).matchers should contain theSameElementsAs Seq(
          SuiteMatcher.Suite("samples.Alpha", TestMatchers.none),
          SuiteMatcher.Wildcard("samples"),
          SuiteMatcher.MembersOnly("other")
        )
      }

      "give each -s the -t and -z after it, up to the next -s" in {
        val arguments = ParsedScalaTestArguments.ofScalatestCommand("-s", "samples.Alpha", "-t", "pushes", "-s", "samples.Beta", "-w", "other", "-z", "adds")
        SuiteMatchers.from(arguments).matchers should contain theSameElementsAs Seq(
          SuiteMatcher.Suite("samples.Alpha", pushes),
          SuiteMatcher.Suite("samples.Beta", adds),
          SuiteMatcher.Wildcard("other")
        )
      }
    }

    "there are none" should {
      "keep every class" in {
        Seq(alpha, beta, gamma).filter(none.matches) shouldBe Seq(alpha, beta, gamma)
      }
    }

    "there are several" should {
      "keep each class that at least one of them matches" in {
        Seq(alpha, beta, gamma).filter(suites("samples.Gamma", "samples.Alpha").matches) shouldBe Seq(alpha, gamma)
      }
    }
  }

  "The test matchers by suite" when {
    "each -s has its own" should {
      "be those of its -s" in {
        SuiteMatchers(Seq(alphaPushes, SuiteMatcher.Suite("samples.Beta", adds))).testMatchersBySuite(TestMatchers.none) shouldBe
          Seq(alpha -> pushes, beta -> adds)
      }
    }

    "two -s name one suite, each with its own" should {
      "be those of both" in {
        SuiteMatchers(Seq(alphaPushes, SuiteMatcher.Suite("samples.Alpha", adds))).testMatchersBySuite(TestMatchers.none) shouldBe
          Seq(alpha -> TestMatchers(pushes.matchers ++ adds.matchers))
      }
    }

    for (
      (flag, matchesAlphaInFull) <- Seq(
        "-w" -> SuiteMatcher.Wildcard("samples"),
        "-m" -> SuiteMatcher.MembersOnly("samples"),
        "-s" -> SuiteMatcher.Suite("samples.Alpha", TestMatchers.none)
      )
    ) {
      s"another $flag without any matches the suite" should {
        val matchers = SuiteMatchers(Seq(matchesAlphaInFull, alphaPushes))

        "be none, so that the suite runs in full" in {
          matchers.testMatchersBySuite(TestMatchers.none) shouldBe Seq(alpha -> TestMatchers.none)
        }

        "be those of its -s where an unattached test matcher applies to every suite" in {
          matchers.testMatchersBySuite(adds) shouldBe Seq(alpha -> pushes)
        }
      }
    }

    "a -w that does not match the suite has none" should {
      "be those of its -s" in {
        SuiteMatchers(Seq(SuiteMatcher.Wildcard("other"), alphaPushes)).testMatchersBySuite(TestMatchers.none) shouldBe Seq(alpha -> pushes)
      }
    }
  }
}
