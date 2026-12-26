package org.scalatest.mill.evaluation

import mill.api.Evaluator
import mill.api.Logger
import mill.api.Task
import mill.scalatest.FailureSignallingLogger

/**
 * Evaluates tasks with Mill. Where `onTaskFailure` is given, Mill stops dispatching tasks once one fails. Where it is
 * not, Mill goes on. Mill's `--keep-going` changes neither.
 *
 * @param evaluator the evaluator of the command
 */
private[mill] final class MillTaskEvaluator(evaluator: Evaluator) extends TaskEvaluator {

  def evaluate[T](tasks: Seq[Task[T]], logger: Logger, onTaskFailure: Option[() => Unit]): Either[Throwable, EvaluatedTasks[Task[?]]] = {
    val evaluationLogger = onTaskFailure.fold(logger)(new FailureSignallingLogger(logger, _))
    MillEvaluatedTasks.evaluate(FailFastEvaluator.from(evaluator, failFast = onTaskFailure.nonEmpty), tasks, evaluationLogger)
  }
}
