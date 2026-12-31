package org.scalatest.mill.evaluation

/**
 * The outcomes of one evaluation.
 *
 * @param outcomes the outcome of each task that ran
 * @param inputs   give the tasks directly upstream of a task
 * @param name     give a task's name, or `None` if it is anonymous
 * @tparam T the type of a task, `mill.api.Task[?]` in a build
 */
private[mill] final class EvaluatedTasks[T](
  outcomes: Map[T, TaskOutcome],
  inputs: T => Seq[T],
  name: T => Option[TaskName]
) {

  /** Give a task's result, which is `Failed` if the task or any task upstream of it failed. */
  def resultOf(task: T): TaskResult[Any] =
    outcomes.get(task) match {
      case Some(TaskOutcome.Succeeded(value)) =>
        TaskResult.Succeeded(value)
      case _ =>
        val failedTasks = failedAtOrUpstreamOf(task)
        if (failedTasks.isEmpty)
          TaskResult.NotRun
        else
          TaskResult.Failed(FailedTask.message(failedTasks))
    }

  private def failedAtOrUpstreamOf(task: T): Seq[FailedTask] =
    for {
      upstream <- UpstreamTasks.atOrUpstreamOf(Seq(task), inputs).toSeq
      error <- outcomes.get(upstream).collect { case TaskOutcome.Failed(error) => error }
    } yield FailedTask(name(upstream), error)
}

private[mill] enum TaskResult[+V] {
  case Succeeded(value: V)
  /** @param message the errors of the task and every task upstream of it */
  case Failed(message: String)
  /** The task was skipped, and neither it nor any task upstream of it failed. */
  case NotRun
}

private[mill] enum TaskOutcome {
  case Succeeded(value: Any)
  case Failed(error: String)
}
