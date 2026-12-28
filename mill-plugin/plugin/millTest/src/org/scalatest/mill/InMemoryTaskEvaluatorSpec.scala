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

  private final class StartedEvaluation(
      threads: InMemoryBuildThreads,
      tasks: Seq[Task[Int]],
      nameOf: Task[?] => Option[TaskName] = _ => None,
      onTaskFailure: () => Unit = () => ()
  ) {

    private var signalCount: Int = 0

    private var evaluated: Option[Either[Throwable, EvaluatedTasks[Task[?]]]] = None

    val evaluator: InMemoryTaskEvaluator = new InMemoryTaskEvaluator(threads, os.pwd, nameOf)

    threads.start("evaluation") {
      val evaluatedTasks = evaluator.evaluate(tasks, Logger.DummyLogger, Some(() => signalFailure()))
      threads.locked { evaluated = Some(evaluatedTasks) }
    }
    threads.awaitIdle()

    def failureSignals: Int = threads.locked(signalCount)

    def hasEnded: Boolean = threads.locked(evaluated.nonEmpty)

    def result: Either[Throwable, EvaluatedTasks[Task[?]]] =
      threads.locked(evaluated).getOrElse(throw new IllegalStateException("the evaluation has not ended"))

    def resultOf(task: Task[?]): TaskResult[Any] = result.toTry.get.resultOf(task)

    private def signalFailure(): Unit = {
      threads.locked { signalCount += 1 }
      onTaskFailure()
    }
  }

  private final class TasksOfTwoModules {

    private val threads: InMemoryBuildThreads = new InMemoryBuildThreads

    private var recordedModules: Vector[String] = Vector.empty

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

    def modulesRun: Seq[String] = threads.locked(recordedModules)

    private def record(module: String): Unit = threads.locked { recordedModules :+= module }
  }

  "An in-memory evaluation" - {
    "runs its tasks in the order that the test chooses, and returns each task's result" in {
      val tasks = new TasksOfTwoModules
      tasks.evaluation.evaluator.run(tasks.webTests)
      tasks.evaluation.evaluator.run(tasks.coreTests)

      tasks.modulesRun shouldBe Seq("web.test", "core.test")
      tasks.evaluation.resultOf(tasks.coreTests) shouldBe TaskResult.Succeeded(2)
      tasks.evaluation.resultOf(tasks.webTests) shouldBe TaskResult.Failed("a test failed")
    }

    "signals a task's failure while another task is still waiting" in {
      val tasks = new TasksOfTwoModules
      tasks.evaluation.evaluator.run(tasks.webTests)

      (tasks.evaluation.failureSignals, tasks.evaluation.hasEnded) shouldBe ((1, false))
      tasks.evaluation.evaluator.waitingTasks shouldBe Seq(tasks.coreTests)
      tasks.evaluation.evaluator.run(tasks.coreTests)
    }

    "if the test fails a task that a waiting task depends on, signals the failure and fails the waiting task without running it" in {
      val tasks = new TasksOfTwoModules
      tasks.evaluation.evaluator.fail(tasks.coreCompile, "Compilation failed")

      (tasks.evaluation.failureSignals, tasks.evaluation.hasEnded) shouldBe ((1, false))
      tasks.evaluation.evaluator.run(tasks.webTests)
      tasks.modulesRun shouldBe Seq("web.test")
      tasks.evaluation.resultOf(tasks.coreTests) shouldBe TaskResult.Failed("core.test.compile Compilation failed")
    }

    "if a task throws" - {
      def evaluateTaskThatThrows(thrown: Throwable): (Task[Int], StartedEvaluation) = {
        val task: Task[Int] = Task.Anon { throw thrown }
        val evaluation = new StartedEvaluation(new InMemoryBuildThreads, Seq(task))
        evaluation.evaluator.run(task)
        (task, evaluation)
      }

      Seq(
        "an exception" -> new IllegalStateException("no such folder"),
        "a `LinkageError`" -> new LinkageError("no such method")
      ).foreach { (kind, thrown) =>
        s"$kind, fails the task and signals the failure" in {
          val (task, evaluation) = evaluateTaskThatThrows(thrown)

          (evaluation.resultOf(task), evaluation.failureSignals) shouldBe ((TaskResult.Failed(thrown.getMessage), 1))
        }
      }

      "another fatal error, returns the error and does not signal a failure" in {
        val thrown = new OutOfMemoryError("Java heap space")
        val (_, evaluation) = evaluateTaskThatThrows(thrown)

        (evaluation.result, evaluation.failureSignals) shouldBe ((Left(thrown), 0))
      }
    }

    "if `onTaskFailure` throws, the test receives that error and the task keeps its own failure" in {
      val task: Task[Int] = Task.Anon { Result.Failure("a test failed") }
      val evaluation =
        new StartedEvaluation(new InMemoryBuildThreads, Seq(task), onTaskFailure = () => throw new IllegalStateException("could not halt"))

      the[IllegalStateException] thrownBy evaluation.evaluator.run(task) should have message "could not halt"
      (evaluation.resultOf(task), evaluation.failureSignals) shouldBe ((TaskResult.Failed("a test failed"), 1))
    }
  }
}
