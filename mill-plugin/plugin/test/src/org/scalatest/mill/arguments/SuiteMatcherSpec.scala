package org.scalatest.mill.arguments

import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class SuiteMatcherSpec extends AnyWordSpec with should.Matchers {

  private val classNames: Seq[String] = Seq("samples.Alpha1", "samples.Alpha10", "samples.ledger.Beta1", "other.Alpha1")

  private def matching(suiteMatcher: SuiteMatcher, names: String*): Seq[String] =
    names.filter(name => suiteMatcher.matches(TestClassName(name)))

  "A suite matcher" when {
    "it is an -s" should {
      "match only the name equal to it" in {
        matching(SuiteMatcher.Suite("samples.Alpha1", TestMatchers.none), classNames*) shouldBe Seq("samples.Alpha1")
      }

      "treat . as a literal character" in {
        matching(SuiteMatcher.Suite("samples.Alpha1", TestMatchers.none), "samplesXAlpha1") shouldBe empty
      }
    }

    "it is a -w" should {
      "match every name that begins with it, in the package and its sub-packages" in {
        matching(SuiteMatcher.Wildcard("samples"), classNames*) shouldBe Seq("samples.Alpha1", "samples.Alpha10", "samples.ledger.Beta1")
      }

      "match a name that begins with it part-way through a segment" in {
        matching(SuiteMatcher.Wildcard("samples.Al"), classNames*) shouldBe Seq("samples.Alpha1", "samples.Alpha10")
      }
    }

    "it is an -m" should {
      "match every name in the package, but not in its sub-packages" in {
        matching(SuiteMatcher.MembersOnly("samples"), classNames*) shouldBe Seq("samples.Alpha1", "samples.Alpha10")
      }
    }
  }
}
