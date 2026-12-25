package org.scalatest.mill.modules

import org.scalatest.arguments.Arguments
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.mill.ParsedScalaTestArguments
import org.scalatest.wordspec.AnyWordSpec

final class ModuleScalaTestArgumentsSpec extends AnyWordSpec with should.Matchers {

  private val module = ModuleName("core.test")

  private def parsedArguments(moduleArguments: Seq[String]): Either[NotTestModuleReason, Arguments.Parsed] =
    ModuleScalaTestArguments.parse(module, moduleArguments)

  "A module's own ScalaTest arguments" when {
    "every flag is one a run receives" should {
      "all be parsed, each with its values" in {
        val arguments = Seq(
          "-Dkey=value",
          "-n", "samples.Fast",
          "-l", "samples.Slow",
          "-P4",
          "-m", "samples",
          "-w", "samples",
          "-F", "2",
          "-T", "100",
          "-t", "adds two numbers",
          "-z", "-y",
          "-S", "42",
          "-W", "60", "30"
        )
        parsedArguments(arguments) shouldBe Right(ParsedScalaTestArguments.of(arguments*))
      }
    }

    "they hold -P more than once" should {
      "give one -P, holding the value ScalaTest's runner takes" in {
        parsedArguments(Seq("-P", "-P4", "-PS")).map(_.args) shouldBe Right(Seq("-P4"))
      }
    }

    "they hold arguments ScalaTest does not recognise" should {
      "be rejected, giving the first such argument" in {
        parsedArguments(Seq("-x", "-l", "samples.Slow", "--not-a-scalatest-argument")) shouldBe
          Left(NotTestModuleReason.UnrecognisedArgument(module, "-x"))
      }
    }

    "they hold a flag followed by a value ScalaTest's runner does not accept" should {
      "be rejected, giving the flag and the runner's message" in {
        parsedArguments(Seq("-l", "samples.Slow", "-F", "fast")) shouldBe
          Left(NotTestModuleReason.InvalidArgument(module, "-F", "-F must be followed by a number, but 'fast' is not a number."))
      }
    }

    "they are empty" should {
      "give no argument" in {
        parsedArguments(Nil) shouldBe Right(Arguments.Parsed())
      }
    }
  }
}
