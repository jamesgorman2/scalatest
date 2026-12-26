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

  private def signalsAFailure(taskOf: BuildWithATaskPerOutcome => Task[Int]): Boolean =
    SampleBuild.within(new BuildWithATaskPerOutcome(_)) { build =>
      build.withEvaluator() { evaluator =>
        val signalled = new AtomicBoolean(false)
        new MillTaskEvaluator(evaluator).evaluate(Seq(taskOf(build)), Logger.DummyLogger, Some(() => signalled.set(true)))
        signalled.get
      }
    }

  private def resultOfTheTaskAfterTheFailedOne(millFailsFast: Boolean, onTaskFailure: Option[() => Unit]): TaskResult[Int] =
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
      "signals a failure upstream of its tasks while another task is still running" in {
        SampleBuild.within(new BuildWithATaskHeldUntilAFailureIsSignalled(_)) { build =>
          build.withEvaluator() { evaluator =>
            new MillTaskEvaluator(evaluator)
              .evaluate(Seq(build.failureSignalledWhileHeld, build.downstreamOfFailing), Logger.DummyLogger, Some(() => build.failureSignalled.countDown()))
              .toTry
              .get
              .typedResultOf(build.failureSignalledWhileHeld) shouldBe TaskResult.Succeeded(true)
          }
        }
      }

      "does not signal a failure where a task succeeds" in {
        signalsAFailure(_.succeeding) shouldBe false
      }

      "does not signal a failure where a task throws a fatal error" in {
        signalsAFailure(_.throwingAFatalError) shouldBe false
      }

      "does not run a task that comes after a failed one, even with Mill's `--keep-going`" in {
        resultOfTheTaskAfterTheFailedOne(millFailsFast = false, onTaskFailure = Some(() => ())) shouldBe TaskResult.NotRun
      }
    }

    "given no function" - {
      "runs a task that comes after a failed one, even without Mill's `--keep-going`" in {
        resultOfTheTaskAfterTheFailedOne(millFailsFast = true, onTaskFailure = None) shouldBe TaskResult.Succeeded(1)
      }
    }
  }
}

private final class BuildWithATaskHeldUntilAFailureIsSignalled(workspace: os.Path) extends SampleBuild(workspace) {

  val failureSignalled: CountDownLatch = new CountDownLatch(1)

  private val heldTaskIsRunning: CountDownLatch = new CountDownLatch(1)

  def failureSignalledWhileHeld: T[Boolean] = Task {
    heldTaskIsRunning.countDown()
    failureSignalled.await(30, TimeUnit.SECONDS)
  }

  // Fails only once `failureSignalledWhileHeld` is running, so that a failure signalled before then cannot pass the
  // test.
  def failing: T[Boolean] = Task {
    if (heldTaskIsRunning.await(30, TimeUnit.SECONDS)) Result.Failure("the disk is full") else Result.Success(true)
  }

  def downstreamOfFailing: T[Boolean] = Task { failing() }

  lazy val millDiscover: Discover = Discover[this.type]
}
