package org.scalatest.arguments

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class WorkerHaltOnFailureArgumentSpec extends AnyWordSpec with Matchers {

  private val parser = ArgumentParser.default.overriddenBy(new WorkerHaltOnFailureArgument.Parser())

  private val haltingOnFailure = Arguments.Parsed(workerHaltOnFailureArgument = Some(WorkerHaltOnFailureArgument()))

  "The argument to halt on failure" when {

    "followed by another argument" should {
      "take no value from it" in {
        parser.split(Seq("--worker-halt-on-failure", "-S", "1")) shouldBe haltingOnFailure.copy(seedArgument = Some(SeedArgument(1)))
      }
    }

    "repeated" should {
      "change nothing" in {
        parser.split(Seq("--worker-halt-on-failure", "--worker-halt-on-failure")) shouldBe haltingOnFailure
      }
    }

    "rendered" should {
      "parse back to the same record" in {
        parser.split(haltingOnFailure.args) shouldBe haltingOnFailure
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
