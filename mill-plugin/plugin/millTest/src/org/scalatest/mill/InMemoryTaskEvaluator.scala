package org.scalatest.mill

import mill.api.Logger
import mill.api.Result
import mill.api.Task
import org.scalatest.mill.evaluation.EvaluatedTasks
import org.scalatest.mill.evaluation.TaskEvaluator
import org.scalatest.mill.evaluation.TaskName
import org.scalatest.mill.evaluation.TaskOutcome
import org.scalatest.mill.evaluation.ThrownException
import org.scalatest.mill.evaluation.UpstreamTasks
import scala.annotation.tailrec
import scala.collection.mutable
import scala.util.control.NonFatal

/**
 * Evaluates tasks without Mill. Each task of an evaluation is held until the test runs it or fails it, so the test chooses
 * the order. It keeps going after a task fails, as Mill does with fail-fast off, and still calls `onTaskFailure`.
 *
 * @param dest   the `Task.dest` of every task
 * @param nameOf give a task's name, or `None` if it is anonymous
 */
private[mill] final class InMemoryTaskEvaluator(threads: SteppedThreads, dest: os.Path, nameOf: Task[?] => Option[TaskName]) extends TaskEvaluator {

  private var latest: Option[Evaluation] = None

  def evaluate[T](tasks: Seq[Task[T]], logger: Logger, onTaskFailure: () => Unit): Either[Throwable, EvaluatedTasks[Task[?]]] = {
    val evaluation = new Evaluation(tasks, logger, onTaskFailure)
    threads.change { latest = Some(evaluation) }
    evaluation.awaitEnd()
  }

  /** The tasks given to the latest evaluation that the test has neither run nor failed, in the order given. */
  def heldTasks: Seq[Task[?]] = threads.change(latest.toSeq.flatMap(_.held))

  /** Run a held task, after each task upstream of it that has not run, until it ends or waits for the test. */
  def run(task: Task[?]): Unit = step(_.run(task))

  /** End a task as failed without running it. It is a held task, or is upstream of one and has not run. */
  def fail(task: Task[?], error: String): Unit = step(_.fail(task, error))

  private def step(take: Evaluation => Unit): Unit = {
    threads.change(take(latest.getOrElse(throw new IllegalStateException("no evaluation has started"))))
    threads.awaitRest()
  }

  private final class Evaluation(tasks: Seq[Task[?]], logger: Logger, onTaskFailure: () => Unit) {

    var held: Seq[Task[?]] = tasks

    private val stepsToStart = mutable.Queue.empty[() => Unit]

    private var stepsToEnd: Int = 0

    private var outcomes: Map[Task[?], TaskOutcome] = Map.empty

    private var thrown: Option[Throwable] = None

    def run(task: Task[?]): Unit = {
      require(held.contains(task), s"$task is not held")
      release(Seq(task))(() => valueOf(task))
    }

    def fail(task: Task[?], error: String): Unit = {
      val downstream = held.filter(isAtOrUpstreamOf(task, _))
      require(downstream.nonEmpty && !outcomes.contains(task), s"$task is not held, or has run")
      release(downstream)(() => end(task, TaskOutcome.Failed(error)))
    }

    private def isAtOrUpstreamOf(task: Task[?], downstream: Task[?]): Boolean =
      UpstreamTasks.atOrUpstreamOf[Task[?]](Seq(downstream), _.inputs).contains(task)

    private def release(released: Seq[Task[?]])(step: () => Unit): Unit = {
      held = held.filterNot(released.contains)
      stepsToStart.enqueue(step)
      stepsToEnd += 1
    }

    /** Start each step on a thread of its own, which inherits the caller's output streams, until no task is held. */
    @tailrec
    def awaitEnd(): Either[Throwable, EvaluatedTasks[Task[?]]] = {
      threads.waitUntil(stepsToStart.nonEmpty || (held.isEmpty && stepsToEnd == 0))
      threads.change(stepsToStart.removeHeadOption()) match {
        case Some(step) =>
          threads.start("in-memory task") {
            try {
              step()
            } finally {
              threads.change { stepsToEnd -= 1 }
            }
          }
          awaitEnd()
        case None =>
          threads.change(thrown.toLeft(new EvaluatedTasks[Task[?]](outcomes, _.inputs, nameOf)))
      }
    }

    /** The task's value, or `None` where it or a task upstream of it failed. */
    private def valueOf(task: Task[?]): Option[Any] =
      threads.change(outcomes.get(task)) match {
        case Some(TaskOutcome.Succeeded(value)) => Some(value)
        case Some(TaskOutcome.Failed(_)) => None
        case None =>
          val inputs = task.inputs.map(valueOf)
          if (inputs.forall(_.nonEmpty)) valueOnceRun(task, inputs.flatten.toIndexedSeq) else None
      }

    private def valueOnceRun(task: Task[?], inputs: IndexedSeq[Any]): Option[Any] =
      try {
        task.evaluate(new SampleTaskCtx(dest, args = inputs, log = logger)) match {
          case Result.Success(value) =>
            end(task, TaskOutcome.Succeeded(value))
            Some(value)
          case failure: Result.Failure =>
            end(task, TaskOutcome.Failed(failure.error))
            None
        }
      } catch {
        // As Mill does, which fails a task for a `LinkageError`, and throws any other fatal error from the evaluation.
        case failure @ (NonFatal(_) | _: LinkageError) =>
          end(task, TaskOutcome.Failed(ThrownException.errorOf(failure)))
          None
        case fatal: Throwable =>
          threads.change { thrown = Some(fatal) }
          None
      }

    private def end(task: Task[?], outcome: TaskOutcome): Unit = {
      threads.change { outcomes = outcomes.updated(task, outcome) }
      outcome match {
        case TaskOutcome.Failed(_) => onTaskFailure()
        case TaskOutcome.Succeeded(_) => ()
      }
    }
  }
}
