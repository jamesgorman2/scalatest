package org.scalatest.mill

import scala.annotation.tailrec

/**
 * @param outcomes the outcome of each task that succeeded or failed; a task the evaluation skipped has none
 * @tparam T the build's handle on a task
 */
private[mill] final class EvaluatedTasks[T](outcomes: Map[T, TaskOutcome], inputs: T => Seq[T], name: T => Option[TaskName]) {

  /** The task's value, or the failures of the task and of every task upstream of it, one per line. */
  def valueOrFailure(task: T): Either[String, Any] =
    outcomes
      .get(task)
      .collect { case TaskOutcome.Succeeded(value) => value }
      .toRight(FailedTask.message(failedAtOrUpstreamOf(task)))

  private def failedAtOrUpstreamOf(task: T): Seq[FailedTask] =
    for {
      upstream <- atOrUpstreamOf(List(task), Set.empty).toSeq
      error <- outcomes.get(upstream).collect { case TaskOutcome.Failed(error) => error }
    } yield FailedTask(name(upstream), error)

  @tailrec
  private def atOrUpstreamOf(pending: List[T], found: Set[T]): Set[T] =
    pending match {
      case Nil => found
      case task :: rest if found.contains(task) => atOrUpstreamOf(rest, found)
      case task :: rest => atOrUpstreamOf(inputs(task).toList ++ rest, found + task)
    }
}

private[mill] enum TaskOutcome {
  case Succeeded(value: Any)
  case Failed(error: String)
}
