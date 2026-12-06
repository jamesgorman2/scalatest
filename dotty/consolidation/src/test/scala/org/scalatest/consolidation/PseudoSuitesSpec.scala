package org.scalatest.consolidation

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should

final class PseudoSuitesSpec extends AnyFreeSpec with should.Matchers with ConsolidatedRuns with EmittedRuns {

  private def abortedSuitesOfARunOf(suiteClass: Class[?], runnerArguments: String*): Vector[String] = {
    val consolidation = started()
    consolidation.addRunOf(eventLogOfFrameworkRun(Seq(suiteClass), runnerArguments))
    consolidation.rootAfterEndingInto().abortedSuites
  }

  "A run whose suites all completed aborts no suite where" - {
    "a suite's tests ran in the per-test instances of RandomTestOrder" in {
      abortedSuitesOfARunOf(classOf[samples.RandomOrderStackSpec]) shouldBe empty
    }
    "a suite's tests ran in the per-test instances of ParallelTestExecution, each run by a DistributedTestRunnerSuite" in {
      abortedSuitesOfARunOf(classOf[samples.ParallelStackSpec]) shouldBe empty
    }
    "a suite ran in the instance that ConfigMapWrapperSuite wraps" in {
      abortedSuitesOfARunOf(classOf[samples.ConfigSpec]) shouldBe empty
    }
  }
}
