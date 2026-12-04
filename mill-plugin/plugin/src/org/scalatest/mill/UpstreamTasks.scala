package org.scalatest.mill

import scala.annotation.tailrec

private[mill] object UpstreamTasks {

  /** Each of `tasks` and every task upstream of them. A task reached by several paths is visited once. */
  def atOrUpstreamOf[T](tasks: Seq[T], inputs: T => Seq[T]): Set[T] = walk(tasks.toList, inputs, Set.empty)

  @tailrec
  private def walk[T](pending: List[T], inputs: T => Seq[T], found: Set[T]): Set[T] =
    pending match {
      case Nil => found
      case task :: rest if found.contains(task) => walk(rest, inputs, found)
      case task :: rest => walk(inputs(task).toList ++ rest, inputs, found + task)
    }
}
