package org.scalatest.mill

import mill.api.Logger
import mill.api.Result
import mill.api.Task
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.evaluation.EvaluatedTasks
import org.scalatest.mill.evaluation.TaskName
import org.scalatest.mill.evaluation.TaskResult

final class InMemoryTaskEvaluatorSpec extends AnyFreeSpec with should.Matchers {

  /** @param onTaskFailure called at each failure that the evaluation signals, once it is counted */
  private final class StartedEvaluation(
      threads: SteppedThreads,
      tasks: Seq[Task[Int]],
      nameOf: Task[?] => Option[TaskName] = _ => None,
      onTaskFailure: () => Unit = () => ()
  ) {

    private var failuresSignalled: Int = 0

    private var evaluated: Option[Either[Throwable, EvaluatedTasks[Task[?]]]] = None

    val evaluator: InMemoryTaskEvaluator = new InMemoryTaskEvaluator(threads, os.pwd, nameOf)

    threads.start("evaluation") {
      val ended = evaluator.evaluate(tasks, Logger.DummyLogger, () => signalFailure())
      threads.locked { evaluated = Some(ended) }
    }
    threads.awaitRest()

    def failures: Int = threads.locked(failuresSignalled)

    def hasEnded: Boolean = threads.locked(evaluated.nonEmpty)

    def result: Either[Throwable, EvaluatedTasks[Task[?]]] =
      threads.locked(evaluated).getOrElse(throw new IllegalStateException("the evaluation has not ended"))

    def resultOf(task: Task[?]): TaskResult[Any] = result.toTry.get.resultOf(task)

    private def signalFailure(): Unit = {
      threads.locked { failuresSignalled += 1 }
      onTaskFailure()
    }
  }

  private final class TasksOfTwoModules {

    private val threads: SteppedThreads = new SteppedThreads

    private var tasksRun: Vector[String] = Vector.empty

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

    val evaluation: StartedEvaluation =
      new StartedEvaluation(threads, Seq(coreTests, webTests), nameOf = task => Option.when(task == coreCompile)(TaskName("core.test.compile")))

    def namesOfTasksRun: Seq[String] = threads.locked(tasksRun)

    private def record(module: String): Unit = threads.locked { tasksRun :+= module }
  }

  "An in-memory evaluation" - {
    "runs its tasks in the test's order, not the order given, and gives each task's result" in {
      val tasks = new TasksOfTwoModules
      tasks.evaluation.evaluator.run(tasks.webTests)
      tasks.evaluation.evaluator.run(tasks.coreTests)

      tasks.namesOfTasksRun shouldBe Seq("web.test", "core.test")
      tasks.evaluation.resultOf(tasks.coreTests) shouldBe TaskResult.Succeeded(2)
      tasks.evaluation.resultOf(tasks.webTests) shouldBe TaskResult.Failed("a test failed")
    }

    "signals a task's failure before it ends, and still holds the other task" in {
      val tasks = new TasksOfTwoModules
      tasks.evaluation.evaluator.run(tasks.webTests)

      (tasks.evaluation.failures, tasks.evaluation.hasEnded) shouldBe ((1, false))
      tasks.evaluation.evaluator.heldTasks shouldBe Seq(tasks.coreTests)
      tasks.evaluation.evaluator.run(tasks.coreTests)
    }

    "where the test fails a task upstream of a held one, signals the failure and fails the held task without running it" in {
      val tasks = new TasksOfTwoModules
      tasks.evaluation.evaluator.fail(tasks.coreCompile, "Compilation failed")

      (tasks.evaluation.failures, tasks.evaluation.hasEnded) shouldBe ((1, false))
      tasks.evaluation.evaluator.run(tasks.webTests)
      tasks.namesOfTasksRun shouldBe Seq("web.test")
      tasks.evaluation.resultOf(tasks.coreTests) shouldBe TaskResult.Failed("core.test.compile Compilation failed")
    }

    "where a task throws" - {
      def evaluationOfATaskThatThrows(thrown: Throwable): (Task[Int], StartedEvaluation) = {
        val task: Task[Int] = Task.Anon { throw thrown }
        val evaluation = new StartedEvaluation(new SteppedThreads, Seq(task))
        evaluation.evaluator.run(task)
        (task, evaluation)
      }

      Seq(
        "an exception" -> new IllegalStateException("no such folder"),
        "a `LinkageError`" -> new LinkageError("no such method")
      ).foreach { (kind, thrown) =>
        s"$kind, fails the task and signals the failure" in {
          val (task, evaluation) = evaluationOfATaskThatThrows(thrown)

          (evaluation.resultOf(task), evaluation.failures) shouldBe ((TaskResult.Failed(thrown.getMessage), 1))
        }
      }

      "another fatal error, gives the error without signalling a failure" in {
        val thrown = new OutOfMemoryError("Java heap space")
        val (_, evaluation) = evaluationOfATaskThatThrows(thrown)

        (evaluation.result, evaluation.failures) shouldBe ((Left(thrown), 0))
      }
    }

    "where the function that it signals a failure to throws, throws that to the test and keeps the task's own error" in {
      val task: Task[Int] = Task.Anon { Result.Failure("a test failed") }
      val evaluation =
        new StartedEvaluation(new SteppedThreads, Seq(task), onTaskFailure = () => throw new IllegalStateException("could not halt"))

      the[IllegalStateException] thrownBy evaluation.evaluator.run(task) should have message "could not halt"
      (evaluation.resultOf(task), evaluation.failures) shouldBe ((TaskResult.Failed("a test failed"), 1))
    }
  }
}
