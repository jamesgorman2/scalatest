package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class PseudoSuitesSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns with EmittedRuns {

  private def abortedSuitesOfARunOf(suiteClass: Class[?]): Vector[String] = {
    val run = recordedRunOf(eventLogOfFrameworkRun(Seq(suiteClass)).map(_.decoded)).withEventStreamEnded
    abortedSuitesAmong(TreeAssembler.topLevelSuitesOf(run))
  }

  "The tree assembler" when {

    "a completed suite's tests ran in the per-test instances of RandomTestOrder" should {
      "abort no suite" in {
        abortedSuitesOfARunOf(classOf[samples.RandomOrderStackSpec]) shouldBe empty
      }
    }

    "a completed suite's tests ran in the per-test instances of ParallelTestExecution" should {
      "abort no suite" in {
        abortedSuitesOfARunOf(classOf[samples.ParallelStackSpec]) shouldBe empty
      }
    }

    "a completed suite ran in the instance that ConfigMapWrapperSuite wraps" should {
      "abort no suite" in {
        abortedSuitesOfARunOf(classOf[samples.ConfigSpec]) shouldBe empty
      }
    }
  }
}
