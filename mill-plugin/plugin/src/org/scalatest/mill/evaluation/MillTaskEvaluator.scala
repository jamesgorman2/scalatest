package org.scalatest.mill.evaluation

import mill.api.Evaluator
import mill.api.Logger
import mill.api.Task
import mill.scalatest.FailureSignallingLogger

/**
 * Evaluates tasks with Mill, which stops dispatching them once one fails exactly where `onTaskFailure` is given, whatever
 * Mill's `--keep-going` says.
 *
 * @param evaluator the evaluator of the command
 */
private[mill] final class MillTaskEvaluator(evaluator: Evaluator) extends TaskEvaluator {

  def evaluate[T](tasks: Seq[Task[T]], logger: Logger, onTaskFailure: Option[() => Unit]): Either[Throwable, EvaluatedTasks[Task[?]]] = {
    val evaluationLogger = onTaskFailure.fold(logger)(new FailureSignallingLogger(logger, _))
    MillEvaluatedTasks.evaluate(FailFastEvaluator.from(evaluator, failFast = onTaskFailure.nonEmpty), tasks, evaluationLogger)
  }
}
