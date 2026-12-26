package org.scalatest.mill.evaluation

import mill.api.Logger
import mill.api.Task

/** The port to Mill's evaluation of tasks. */
private[mill] trait TaskEvaluator {

  /**
   * Evaluate the tasks. Give what the evaluation throws, such as where a task throws a fatal error, as a `Left`.
   *
   * @param logger take the output of the tasks, and of every task upstream of them
   */
  def evaluate[T](tasks: Seq[Task[T]], logger: Logger): Either[Throwable, EvaluatedTasks[Task[?]]]
}

extension (evaluated: EvaluatedTasks[Task[?]]) {

  /** Give a task's result, as `EvaluatedTasks.resultOf` does, with the type of the task's value. */
  // Mill keeps every task's value as `Any`; the task's own type says what that value is.
  private[mill] def typedResultOf[V](task: Task[V]): TaskResult[V] = evaluated.resultOf(task).asInstanceOf[TaskResult[V]]
}
