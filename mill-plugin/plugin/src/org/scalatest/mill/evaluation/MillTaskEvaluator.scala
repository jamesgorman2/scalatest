package org.scalatest.mill.evaluation

import mill.api.Evaluator
import mill.api.ExecResult
import mill.api.Logger
import mill.api.Task
import mill.api.Val
import mill.scalatest.FailureSignallingLogger

import scala.util.Try

/**
 * Evaluates tasks with Mill. If `onTaskFailure` is defined, Mill does not start any more tasks after one fails. Otherwise,
 * Mill continues with the tasks that do not depend on the failed task. Mill's `--keep-going` has no effect on either case.
 */
private[mill] final class MillTaskEvaluator(evaluator: Evaluator) extends TaskEvaluator {

  def evaluate[T](tasks: Seq[Task[T]], logger: Logger, onTaskFailure: Option[() => Unit]): Either[Throwable, EvaluatedTasks[Task[?]]] = {
    val evaluationLogger = onTaskFailure.fold(logger)(new FailureSignallingLogger(logger, _))
    MillTaskEvaluator.evaluate(FailFastEvaluator.from(evaluator, failFast = onTaskFailure.nonEmpty), tasks, evaluationLogger)
  }
}

private[mill] object MillTaskEvaluator {

  /** Evaluates the tasks like [[TaskEvaluator.evaluate]], but with the fail-fast setting that `evaluator` already has. */
  def evaluate[T](evaluator: Evaluator, tasks: Seq[Task[T]], logger: Logger): Either[Throwable, EvaluatedTasks[Task[?]]] =
    Try(evaluator.execute(tasks, logger = logger)).toEither.map(evaluatedTasksOf)

  private def evaluatedTasksOf(evaluation: Evaluator.Result[?]): EvaluatedTasks[Task[?]] =
    new EvaluatedTasks(
      evaluation.executionResults.transitiveResults.flatMap((task, result) => outcomeOf(result).map(task -> _)),
      _.inputs,
      nameOf
    )

  private def outcomeOf(result: ExecResult[Val]): Option[TaskOutcome] =
    result.asSuccess
      .map(success => TaskOutcome.Succeeded(success.value.value))
      .orElse(result.asFailing.map(failing => TaskOutcome.Failed(errorOf(failing))))

  private def nameOf(task: Task[?]): Option[TaskName] =
    task match {
      // A named task's segments are `private[mill]`, but its `toString` returns the task's name as Mill writes it.
      case named: Task.Named[?] => Some(TaskName(named.toString))
      case _ => None
    }

  private def errorOf(failing: ExecResult.Failing[?]): String =
    failing match {
      case failure: ExecResult.Failure[?] => failure.msg.strip
      case exception: ExecResult.Exception => ThrownException.errorOf(exception.throwable)
    }
}
