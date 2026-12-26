package org.scalatest.tools

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import sbt.testing.{ TestSelector, TestWildcardSelector }

final class JsNativeRunArgumentsSpec extends AnyWordSpec with Matchers {

  private def rejectionOf(arguments: String*): String =
    intercept[IllegalArgumentException](JsNativeRunArguments.parse(arguments.toArray)).getMessage

  "The Scala.js and Scala Native run arguments" when {

    "given a flag the platforms do not support" should {
      "reject a flag matched exactly, naming it" in {
        for (flag <- List("-A", "-b", "-F", "-j", "-k", "-K", "-M", "-R", "-T", "-u", "-W", "-y")) {
          withClue(flag) {
            rejectionOf(flag, "value") shouldBe s"Argument not supported by ScalaTest-js: $flag"
          }
        }
      }

      "reject a flag matched by its prefix, naming the whole argument" in {
        for (argument <- List("-CD", "-Dkey=value", "-eD", "-fD", "-gD", "-hD", "-P4")) {
          withClue(argument) {
            rejectionOf(argument) shouldBe s"Argument not supported by ScalaTest-js: $argument"
          }
        }
      }
    }

    "given a suite or a nested suite" should {
      "reject it, pointing to sbt's test-only" in {
        for (flag <- List("-s", "-i")) {
          withClue(flag) {
            rejectionOf(flag, "samples.ExampleSpec") shouldBe
              "Specifying a suite (-s <suite>) or nested suite (-i <nested suite>) is not supported when running ScalaTest from sbt; Please use sbt's test-only instead."
          }
        }
      }
    }

    "given discovery suffixes" should {
      "accept -q with its value and drop it" in {
        val arguments = JsNativeRunArguments.parse(Array("-q", "(", "-n", "Fast"))
        arguments.tagsToInclude shouldBe Set("Fast")
      }

      "accept -q with no value" in {
        JsNativeRunArguments.parse(Array("-q")).tagsToIncludeArgs shouldBe Nil
      }

      "accept -Q and drop it" in {
        JsNativeRunArguments.parse(Array("-Q", "-n", "Fast")).tagsToInclude shouldBe Set("Fast")
      }
    }

    "given a flag no runner on the platforms recognises" should {
      "reject the test event log argument as unrecognised" in {
        rejectionOf("--test-event-log", "out/events.log") shouldBe "Argument unrecognized by ScalaTest's Runner: --test-event-log"
      }

      "reject a test of one suite as unrecognised" in {
        rejectionOf("--suite-test", "my.Spec", "-t", "a test") shouldBe "Argument unrecognized by ScalaTest's Runner: --suite-test"
      }

      "reject the argument to halt on failure as unrecognised" in {
        rejectionOf("--worker-halt-on-failure") shouldBe "Argument unrecognized by ScalaTest's Runner: --worker-halt-on-failure"
      }

      "reject the long-deprecated flags as unrecognised" in {
        for (flag <- List("-c", "-p", "-r")) {
          withClue(flag) {
            rejectionOf(flag) shouldBe s"Argument unrecognized by ScalaTest's Runner: $flag"
          }
        }
      }
    }

    "given the standard output reporter" should {
      "reject a second one" in {
        rejectionOf("-oD", "-oW") shouldBe "Only one -o can be passed in as test argument."
      }

      "present what its configuration asks for" in {
        val arguments = JsNativeRunArguments.parse(Array("-oDFTWK"))
        arguments.reporterArgs shouldBe List("-oWDFTK")
        arguments.presentAllDurations shouldBe true
        arguments.presentInColor shouldBe false
        arguments.presentShortStackTraces shouldBe true
        arguments.presentFullStackTraces shouldBe true
        arguments.presentReminder shouldBe true
        arguments.presentReminderWithShortStackTraces shouldBe true
        arguments.presentReminderWithoutCanceledTests shouldBe true
        arguments.presentUnformatted shouldBe false
      }
    }

    "given no standard output reporter" should {
      "present in colour and nothing else" in {
        val arguments = JsNativeRunArguments.parse(Array.empty)
        arguments.configSet shouldBe Set.empty
        arguments.presentInColor shouldBe true
        List(
          arguments.presentAllDurations,
          arguments.presentShortStackTraces,
          arguments.presentFullStackTraces,
          arguments.presentUnformatted,
          arguments.presentReminder,
          arguments.presentReminderWithShortStackTraces,
          arguments.presentReminderWithFullStackTraces,
          arguments.presentReminderWithoutCanceledTests,
          arguments.presentFilePathname,
          arguments.presentJson
        ) shouldBe List.fill(10)(false)
      }
    }

    "given test names and substrings" should {
      "select them in order" in {
        val arguments = JsNativeRunArguments.parse(Array("-t", "a test", "-z", "part"))
        arguments.selectors shouldBe List(new TestSelector("a test"), new TestWildcardSelector("part"))
        arguments.suiteArgs shouldBe List("-t", "a test", "-z", "part")
      }

      "take a value that looks like a flag as the name" in {
        JsNativeRunArguments.parse(Array("-t", "-oD")).selectors shouldBe List(new TestSelector("-oD"))
      }
    }

    "given tags, packages and a seed" should {
      "keep each with the arguments that gave it" in {
        val arguments =
          JsNativeRunArguments.parse(Array("-n", "Fast Slow", "-l", "Db", "-m", "org.a", "-w", "org.b", "-S", "42"))
        arguments.tagsToInclude shouldBe Set("Fast", "Slow")
        arguments.tagsToIncludeArgs shouldBe List("-n", "Fast", "-n", "Slow")
        arguments.tagsToExclude shouldBe Set("Db")
        arguments.tagsToExcludeArgs shouldBe List("-l", "Db")
        arguments.membersOnly shouldBe List("org.a")
        arguments.membersOnlyArgs shouldBe List("-m", "org.a")
        arguments.wildcard shouldBe List("org.b")
        arguments.wildcardArgs shouldBe List("-w", "org.b")
        arguments.seed shouldBe Some(42L)
        arguments.seedArgs shouldBe List("-S", "42")
      }
    }
  }
}
