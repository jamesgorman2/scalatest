package org.scalatest.mill.evaluation

import mill.api.Evaluator
import mill.api.ExecResult
import mill.api.Logger
import mill.api.Task
import mill.api.Val

import scala.util.Try

private[mill] final class MillEvaluatedTasks private (tasks: EvaluatedTasks[Task[?]]) {

  // Mill keeps every task's value as `Any`; the task's own type says what that value is.
  def resultOf[V](task: Task[V]): TaskResult[V] = tasks.resultOf(task).asInstanceOf[TaskResult[V]]
}

private[mill] object MillEvaluatedTasks {

  /** Evaluate the tasks. Give what Mill's evaluation throws, such as where a task throws a fatal error, as a `Left`. */
  def evaluate[T](evaluator: Evaluator, tasks: Seq[Task[T]], logger: Logger): Either[Throwable, MillEvaluatedTasks] =
    Try(evaluator.execute(tasks, logger = logger)).toEither.map(of)

  private def of(evaluation: Evaluator.Result[?]): MillEvaluatedTasks =
    new MillEvaluatedTasks(
      new EvaluatedTasks(
        evaluation.executionResults.transitiveResults.flatMap((task, result) => outcomeOf(result).map(task -> _)),
        _.inputs,
        nameOf
      )
    )

  private def outcomeOf(result: ExecResult[Val]): Option[TaskOutcome] =
    result.asSuccess
      .map(success => TaskOutcome.Succeeded(success.value.value))
      .orElse(result.asFailing.map(failing => TaskOutcome.Failed(errorOf(failing))))

  private def nameOf(task: Task[?]): Option[TaskName] =
    task match {
      // A named task's segments are `private[mill]`; its `toString` renders them, as Mill writes the task's name.
      case named: Task.Named[?] => Some(TaskName(named.toString))
      case _ => None
    }

  private def errorOf(failing: ExecResult.Failing[?]): String =
    failing match {
      case failure: ExecResult.Failure[?] => failure.msg.strip
      case exception: ExecResult.Exception => ThrownException.errorOf(exception.throwable)
    }
}
