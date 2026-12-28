package org.scalatest.arguments

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class WorkerHaltOnFailureArgumentSpec extends AnyWordSpec with Matchers {

  private val parser = ArgumentParser.default.overriddenBy(new WorkerHaltOnFailureArgument.Parser())

  private val parsedArgument = Arguments.Parsed(workerHaltOnFailureArgument = Some(WorkerHaltOnFailureArgument()))

  "The argument to halt on failure" when {

    "followed by another argument" should {
      "not use that argument as its value" in {
        parser.split(Seq("--worker-halt-on-failure", "-S", "1")) shouldBe parsedArgument.copy(seedArgument = Some(SeedArgument(1)))
      }
    }

    "repeated" should {
      "have the same effect as when it is given once" in {
        parser.split(Seq("--worker-halt-on-failure", "--worker-halt-on-failure")) shouldBe parsedArgument
      }
    }

    "converted to runner arguments" should {
      "be parsed back to the same value" in {
        parser.split(parsedArgument.args) shouldBe parsedArgument
      }
    }
  }

  "The default argument parser" when {

    "given the argument to halt on failure" should {
      "return it as unrecognised" in {
        ArgumentParser.default.split(Seq("--worker-halt-on-failure")) shouldBe Arguments.Unrecognised("--worker-halt-on-failure")
      }
    }
  }
}
