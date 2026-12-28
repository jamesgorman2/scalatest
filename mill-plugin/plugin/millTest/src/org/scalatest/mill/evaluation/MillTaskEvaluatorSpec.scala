package org.scalatest.mill.evaluation

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import mill.api.Discover
import mill.api.Logger
import mill.api.Result
import mill.api.Task
import mill.api.Task.Simple as T
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.SampleBuild

final class MillTaskEvaluatorSpec extends AnyFreeSpec with should.Matchers {

  private def signalsFailure(selectTask: BuildWithATaskPerOutcome => Task[Int]): Boolean =
    SampleBuild.within(new BuildWithATaskPerOutcome(_)) { build =>
      build.withEvaluator() { evaluator =>
        val isSignalled = new AtomicBoolean(false)
        new MillTaskEvaluator(evaluator).evaluate(Seq(selectTask(build)), Logger.DummyLogger, Some(() => isSignalled.set(true)))
        isSignalled.get
      }
    }

  private def resultOfTaskAfterFailure(millFailsFast: Boolean, onTaskFailure: Option[() => Unit]): TaskResult[Int] =
    SampleBuild.within(new BuildWithATaskPerOutcome(_)) { build =>
      build.withEvaluator(failFast = millFailsFast, threads = 1) { evaluator =>
        new MillTaskEvaluator(evaluator)
          .evaluate(Seq(build.failing, build.succeeding), Logger.DummyLogger, onTaskFailure)
          .toTry
          .get
          .typedResultOf(build.succeeding)
      }
    }

  "Mill's evaluation of tasks" - {
    "given a function to call when a task fails" - {
      "signals the failure of a task that its tasks depend on while another task is still running" in {
        SampleBuild.within(new BuildWithATaskThatWaitsForAFailureSignal(_)) { build =>
          build.withEvaluator() { evaluator =>
            new MillTaskEvaluator(evaluator)
              .evaluate(Seq(build.receivesFailureSignal, build.dependsOnFailing), Logger.DummyLogger, Some(() => build.failureSignalled.countDown()))
              .toTry
              .get
              .typedResultOf(build.receivesFailureSignal) shouldBe TaskResult.Succeeded(true)
          }
        }
      }

      "does not signal a failure if a task succeeds" in {
        signalsFailure(_.succeeding) shouldBe false
      }

      "does not signal a failure if a task throws a fatal error" in {
        signalsFailure(_.throwingAFatalError) shouldBe false
      }

      "does not run a task that comes after a failed one, even with Mill's `--keep-going`" in {
        resultOfTaskAfterFailure(millFailsFast = false, onTaskFailure = Some(() => ())) shouldBe TaskResult.NotRun
      }
    }

    "without that function" - {
      "runs a task that comes after a failed one, even without Mill's `--keep-going`" in {
        resultOfTaskAfterFailure(millFailsFast = true, onTaskFailure = None) shouldBe TaskResult.Succeeded(1)
      }
    }
  }
}

private final class BuildWithATaskThatWaitsForAFailureSignal(workspace: os.Path) extends SampleBuild(workspace) {

  val failureSignalled: CountDownLatch = new CountDownLatch(1)

  private val waitStarted: CountDownLatch = new CountDownLatch(1)

  def receivesFailureSignal: T[Boolean] = Task {
    waitStarted.countDown()
    failureSignalled.await(30, TimeUnit.SECONDS)
  }

  // Fails only after `receivesFailureSignal` starts, so the test cannot pass because of an earlier signal.
  def failing: T[Boolean] = Task {
    if (waitStarted.await(30, TimeUnit.SECONDS)) Result.Failure("the disk is full") else Result.Success(true)
  }

  def dependsOnFailing: T[Boolean] = Task { failing() }

  lazy val millDiscover: Discover = Discover[this.type]
}
