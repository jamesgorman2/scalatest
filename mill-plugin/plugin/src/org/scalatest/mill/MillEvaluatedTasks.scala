package org.scalatest.mill

import mill.api.Evaluator
import mill.api.ExecResult
import mill.api.Task
import mill.api.Val

private[mill] final class MillEvaluatedTasks private (tasks: EvaluatedTasks[Task[?]]) {

  // Mill keeps every task's value as `Any`; the task's own type says what that value is.
  def valueOrFailure[V](task: Task[V]): Either[String, V] = tasks.valueOrFailure(task).map(_.asInstanceOf[V])
}

private[mill] object MillEvaluatedTasks {

  def of(evaluation: Evaluator.Result[?]): MillEvaluatedTasks =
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

  private def errorOf(failing: ExecResult.Failing[?]): String = {
    val error = failing match {
      case failure: ExecResult.Failure[?] => failure.msg
      case exception: ExecResult.Exception => ThrownException.from(exception.throwable).error
    }
    // A failed Coursier resolution reaches a task as an exception whose message begins and ends with a line break.
    error.strip
  }
}
