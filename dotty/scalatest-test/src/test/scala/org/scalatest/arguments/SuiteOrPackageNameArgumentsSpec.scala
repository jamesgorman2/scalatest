package org.scalatest.arguments

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class SuiteOrPackageNameArgumentsSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  private final case class NameArgument(flag: String, description: String, namesOf: Arguments.Parsed => Option[Seq[String]])

  private val nameArguments = List(
    NameArgument("-j", "JUnit class", _.junitClassArgument.map(_.classNames)),
    NameArgument("-m", "members-only", _.membersOnlyArgument.map(_.packageNames)),
    NameArgument("-b", "TestNG XML", _.testNgXmlArgument.map(_.fileNames)),
    NameArgument("-w", "wildcard", _.wildcardArgument.map(_.packageNames))
  )

  nameArguments.foreach { nameArgument =>
    val flag = nameArgument.flag

    s"The ${nameArgument.description} argument, $flag," when {

      "given a name" should {
        "give the name" in {
          nameArgument.namesOf(parsed(flag, "my.name")) shouldBe Some(Seq("my.name"))
        }
      }

      "given a name that begins with a dash" should {
        "reject it" in {
          parse(flag, "-x") shouldBe
            Arguments.Invalid(flag, Seq("-x"), s"Expecting a Suite class name or package name to follow $flag, but got: -x")
        }
      }

      "given no name" should {
        "reject it" in {
          parse(flag) shouldBe Arguments.Invalid(flag, Seq.empty, s"Last element must be a Suite class name or package name, not a $flag.")
        }
      }

      "repeated" should {
        "keep every name, in order" in {
          nameArgument.namesOf(parsed(flag, "my.first", flag, "my.second")) shouldBe Some(Seq("my.first", "my.second"))
        }
      }

      "rendered" should {
        "parse back to the same argument" in {
          rendersArgsThatParseBack(flag, "my.first", flag, "my.second")
        }
      }
    }
  }
}
