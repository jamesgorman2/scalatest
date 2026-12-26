package org.scalatest.mill.evaluation

import mill.api.Logger
import mill.api.Task

/** The port to Mill's evaluation of tasks. */
private[mill] trait TaskEvaluator {

  /**
   * Evaluate the tasks. Give what the evaluation throws, such as where a task throws a fatal error, as a `Left`.
   *
   * @param logger        take the output of the tasks, and of every task upstream of them
   * @param onTaskFailure called as soon as any of the tasks, or a task upstream of them, fails, and possibly again.
   *                      Calls can be concurrent, on different threads of the evaluation. Other tasks can still be
   *                      running, so the function must not wait for a task or a worker, and must not throw. A fatal
   *                      error does not call it, and an evaluation that keeps going after a failure does not have to.
   */
  def evaluate[T](tasks: Seq[Task[T]], logger: Logger, onTaskFailure: () => Unit): Either[Throwable, EvaluatedTasks[Task[?]]]
}

extension (evaluated: EvaluatedTasks[Task[?]]) {

  // Mill keeps every task's value as `Any`; the task's own type says what that value is.
  private[mill] def typedResultOf[V](task: Task[V]): TaskResult[V] = evaluated.resultOf(task).asInstanceOf[TaskResult[V]]
}
