package org.scalatest.mill.evaluation

import mill.api.Logger
import mill.api.Task

/** The port to Mill's evaluation of tasks. */
private[mill] trait TaskEvaluator {

  /**
   * Evaluates the tasks. If the evaluation throws, such as when a task throws a fatal error, returns the error as a
   * `Left`.
   *
   * If `onTaskFailure` is defined, the evaluation can skip any task that has not started when another task fails.
   * Otherwise, it skips only the tasks that depend on a failed task.
   *
   * @param logger        receives the output of the tasks, and of every task that they depend on
   * @param onTaskFailure called as soon as one of the tasks, or a task that they depend on, fails. It can be called more
   *                      than once, and on several threads at once. It runs inside the evaluation, so it must not throw,
   *                      and must not wait for a task or a worker. It is not called for a fatal error.
   */
  def evaluate[T](tasks: Seq[Task[T]], logger: Logger, onTaskFailure: Option[() => Unit]): Either[Throwable, EvaluatedTasks[Task[?]]]
}

extension (evaluated: EvaluatedTasks[Task[?]]) {

  // Mill returns the value of every task as `Any`. The cast restores the type that the task declares.
  private[mill] def typedResultOf[V](task: Task[V]): TaskResult[V] = evaluated.resultOf(task).asInstanceOf[TaskResult[V]]
}
