package org.scalatest.mill

import mill.api.Logger
import mill.api.Result
import mill.api.Task
import org.scalatest.matchers.should
import org.scalatest.mill.evaluation.EvaluatedTasks
import org.scalatest.mill.evaluation.TaskName
import org.scalatest.mill.evaluation.TaskResult
import org.scalatest.wordspec.AnyWordSpec

final class InMemoryTaskEvaluatorSpec extends AnyWordSpec with should.Matchers {

  /** An evaluation of the tasks of `core.test` and `web.test`, each of which takes the module's compile. */
  private final class EvaluationOfTwoModules {

    private val threads: SteppedThreads = new SteppedThreads

    private var tasksRun: Vector[String] = Vector.empty

    private var failuresSignalled: Int = 0

    private var evaluated: Option[Either[Throwable, EvaluatedTasks[Task[?]]]] = None

    val coreCompile: Task[Int] = Task.Anon(1)

    val coreTests: Task[Int] = Task.Anon {
      val compiled = coreCompile()
      record("core.test")
      Result.Success(compiled + 1)
    }

    val webTests: Task[Int] = Task.Anon {
      record("web.test")
      Result.Failure("a test failed")
    }

    val evaluator: InMemoryTaskEvaluator =
      new InMemoryTaskEvaluator(threads, os.pwd, task => Option.when(task == coreCompile)(TaskName("core.test.compile")))

    threads.start("evaluation of two modules") {
      val ended = evaluator.evaluate(Seq(coreTests, webTests), Logger.DummyLogger, () => threads.change { failuresSignalled += 1 })
      threads.change { evaluated = Some(ended) }
    }
    threads.awaitRest()

    def namesOfTasksRun: Seq[String] = threads.change(tasksRun)

    def failures: Int = threads.change(failuresSignalled)

    def hasEnded: Boolean = threads.change(evaluated.nonEmpty)

    def resultOf(task: Task[?]): TaskResult[Any] =
      threads.change(evaluated).getOrElse(throw new IllegalStateException("the evaluation has not ended")).toTry.get.resultOf(task)

    private def record(module: String): Unit = threads.change { tasksRun :+= module }
  }

  "An in-memory evaluation" when {
    "the test runs its tasks in another order than they were given" should {
      "run them in the test's order, and give each task's result" in {
        val evaluation = new EvaluationOfTwoModules
        evaluation.evaluator.run(evaluation.webTests)
        evaluation.evaluator.run(evaluation.coreTests)

        evaluation.namesOfTasksRun shouldBe Seq("web.test", "core.test")
        evaluation.resultOf(evaluation.coreTests) shouldBe TaskResult.Succeeded(2)
        evaluation.resultOf(evaluation.webTests) shouldBe TaskResult.Failed("a test failed")
      }
    }

    "a task fails while another is held" should {
      "signal the failure before it ends, and still hold the other" in {
        val evaluation = new EvaluationOfTwoModules
        evaluation.evaluator.run(evaluation.webTests)

        (evaluation.failures, evaluation.hasEnded) shouldBe ((1, false))
        evaluation.evaluator.heldTasks shouldBe Seq(evaluation.coreTests)
        evaluation.evaluator.run(evaluation.coreTests)
      }
    }

    "the test fails a task that is upstream of a held one" should {
      "signal the failure, and fail the held task without running it, naming the task that failed" in {
        val evaluation = new EvaluationOfTwoModules
        evaluation.evaluator.fail(evaluation.coreCompile, "Compilation failed")

        (evaluation.failures, evaluation.hasEnded) shouldBe ((1, false))
        evaluation.evaluator.run(evaluation.webTests)
        evaluation.namesOfTasksRun shouldBe Seq("web.test")
        evaluation.resultOf(evaluation.coreTests) shouldBe TaskResult.Failed("core.test.compile Compilation failed")
      }
    }

    "a task throws a fatal error" should {
      "give the error once every task has ended, without signalling a failure" in {
        val threads = new SteppedThreads
        val evaluator = new InMemoryTaskEvaluator(threads, os.pwd, _ => None)
        val thrown = new OutOfMemoryError("Java heap space")
        val task: Task[Unit] = Task.Anon { throw thrown }
        var signalled = false
        var evaluated = Option.empty[Either[Throwable, EvaluatedTasks[Task[?]]]]
        threads.start("evaluation that throws") {
          evaluated = Some(evaluator.evaluate(Seq(task), Logger.DummyLogger, () => signalled = true))
        }
        threads.awaitRest()
        evaluator.run(task)

        threads.change((evaluated, signalled)) shouldBe ((Some(Left(thrown)), false))
      }
    }
  }
}
