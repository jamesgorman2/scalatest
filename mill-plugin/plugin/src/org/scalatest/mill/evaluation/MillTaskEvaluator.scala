package org.scalatest.mill.evaluation

import mill.api.Evaluator
import mill.api.ExecResult
import mill.api.Logger
import mill.api.Task
import mill.api.Val
import mill.scalatest.FailureSignallingLogger

import scala.util.Try

/**
 * Evaluates tasks with Mill. Where `onTaskFailure` is given, Mill stops dispatching tasks once one fails. Where it is
 * not, Mill goes on. Mill's `--keep-going` changes neither.
 *
 * @param evaluator the evaluator of the command
 */
private[mill] final class MillTaskEvaluator(evaluator: Evaluator) extends TaskEvaluator {

  def evaluate[T](tasks: Seq[Task[T]], logger: Logger, onTaskFailure: Option[() => Unit]): Either[Throwable, EvaluatedTasks[Task[?]]] = {
    val evaluationLogger = onTaskFailure.fold(logger)(new FailureSignallingLogger(logger, _))
    MillTaskEvaluator.evaluate(FailFastEvaluator.from(evaluator, failFast = onTaskFailure.nonEmpty), tasks, evaluationLogger)
  }
}

private[mill] object MillTaskEvaluator {

  /** Evaluate the tasks as [[TaskEvaluator.evaluate]] does, except that `evaluator`'s own setting decides fail-fast. */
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
