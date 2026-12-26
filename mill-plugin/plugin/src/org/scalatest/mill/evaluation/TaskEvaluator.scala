package org.scalatest.mill.evaluation

import mill.api.Logger
import mill.api.Task

/** The port to Mill's evaluation of tasks. */
private[mill] trait TaskEvaluator {

  /**
   * Evaluate the tasks. Give what the evaluation throws, such as where a task throws a fatal error, as a `Left`.
   *
   * @param logger        take the output of the tasks, and of every task upstream of them
   * @param onTaskFailure called as soon as one of the tasks, or a task upstream of them, fails. It can be called again,
   *                      and concurrently. It runs inside the evaluation, so it must not throw, or wait for a task or a
   *                      worker. It is not called for a fatal error, and need not be called where the evaluation keeps
   *                      going after a failure.
   */
  def evaluate[T](tasks: Seq[Task[T]], logger: Logger, onTaskFailure: () => Unit): Either[Throwable, EvaluatedTasks[Task[?]]]
}

extension (evaluated: EvaluatedTasks[Task[?]]) {

  // Mill keeps every task's value as `Any`; the task's own type says what that value is.
  private[mill] def typedResultOf[V](task: Task[V]): TaskResult[V] = evaluated.resultOf(task).asInstanceOf[TaskResult[V]]
}
