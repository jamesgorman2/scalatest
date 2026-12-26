package org.scalatest.mill.evaluation

import mill.api.Evaluator
import mill.api.EvaluatorProxy
import mill.api.Logger
import org.scalatest.matchers.should
import org.scalatest.mill.SampleBuild
import org.scalatest.wordspec.AnyWordSpec

final class FailFastEvaluatorSpec extends AnyWordSpec with should.Matchers {

  private def resultOfTheTaskAfterTheFailedOne(evaluator: Evaluator, build: BuildWithATaskPerOutcome): TaskResult[Int] =
    MillEvaluatedTasks.evaluate(evaluator, Seq(build.failing, build.succeeding), Logger.DummyLogger).toTry.get.typedResultOf(build.succeeding)

  "An evaluator with fail-fast on, from one that keeps going" should {
    "not run a task dispatched after another fails" in {
      SampleBuild.within(new BuildWithATaskPerOutcome(_)) { build =>
        build.withEvaluator(failFast = false, threads = 1) { keepsGoing =>
          resultOfTheTaskAfterTheFailedOne(FailFastEvaluator.from(keepsGoing, failFast = true), build) shouldBe TaskResult.NotRun
        }
      }
    }
  }

  "An evaluator with fail-fast off, from one that fails fast" should {
    "run a task dispatched after another fails" in {
      SampleBuild.within(new BuildWithATaskPerOutcome(_)) { build =>
        build.withEvaluator(failFast = true, threads = 1) { failsFast =>
          resultOfTheTaskAfterTheFailedOne(FailFastEvaluator.from(failsFast, failFast = false), build) shouldBe TaskResult.Succeeded(1)
        }
      }
    }

    "do so where Mill gives the evaluator behind proxies" in {
      SampleBuild.within(new BuildWithATaskPerOutcome(_)) { build =>
        build.withEvaluator(failFast = true, threads = 1) { failsFast =>
          val proxy = new EvaluatorProxy(() => new EvaluatorProxy(() => failsFast))
          resultOfTheTaskAfterTheFailedOne(FailFastEvaluator.from(proxy, failFast = false), build) shouldBe TaskResult.Succeeded(1)
        }
      }
    }
  }
}
