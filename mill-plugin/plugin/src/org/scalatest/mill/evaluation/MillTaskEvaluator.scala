package org.scalatest.mill.evaluation

import mill.api.Evaluator
import mill.api.Logger
import mill.api.Task

/**
 * @param evaluator the evaluator of the command
 * @param failFast  whether an evaluation stops dispatching tasks once one fails, whatever Mill's `--keep-going` says
 */
private[mill] final class MillTaskEvaluator(evaluator: Evaluator, failFast: Boolean) extends TaskEvaluator {

  private lazy val failFastEvaluator: Evaluator = FailFastEvaluator.from(evaluator, failFast)

  def evaluate[T](tasks: Seq[Task[T]], logger: Logger): Either[Throwable, EvaluatedTasks[Task[?]]] =
    MillEvaluatedTasks.evaluate(failFastEvaluator, tasks, logger)
}
