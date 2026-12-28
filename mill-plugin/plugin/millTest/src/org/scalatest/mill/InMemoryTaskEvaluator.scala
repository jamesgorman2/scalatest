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
 * Evaluates tasks without Mill. Each task waits until the test runs it or fails it, so the test chooses the order. The
 * evaluation continues after a task fails, even if `onTaskFailure` is defined.
 *
 * @param dest   the `Task.dest` of every task
 * @param nameOf returns the name of a task, or `None` if the task is anonymous
 */
private[mill] final class InMemoryTaskEvaluator(threads: InMemoryBuildThreads, dest: os.Path, nameOf: Task[?] => Option[TaskName]) extends TaskEvaluator {

  private var latestEvaluation: Option[Evaluation] = None

  def evaluate[T](tasks: Seq[Task[T]], logger: Logger, onTaskFailure: Option[() => Unit]): Either[Throwable, EvaluatedTasks[Task[?]]] = {
    val evaluation = new Evaluation(tasks, logger, onTaskFailure)
    threads.locked { latestEvaluation = Some(evaluation) }
    evaluation.awaitEnd()
  }

  /** The tasks of the latest evaluation that the test has not run or failed, in the order given. */
  def waitingTasks: Seq[Task[?]] = threads.locked(latestEvaluation.toSeq.flatMap(_.waiting))

  /** Runs a waiting task until it ends or waits for the test. The tasks that it depends on run first, if they have not run. */
  def run(task: Task[?]): Unit = step(_.run(task))

  /**
   * Fails a task without running it. The task must be waiting, or must be a task that has not run and that a waiting task
   * depends on. Each waiting task that depends on it also fails without running.
   */
  def fail(task: Task[?], error: String): Unit = step(_.fail(task, error))

  private def step(action: Evaluation => Unit): Unit = {
    threads.locked(action(latestEvaluation.getOrElse(throw new IllegalStateException("no evaluation has started"))))
    threads.awaitIdle()
  }

  private final class Evaluation(tasks: Seq[Task[?]], logger: Logger, onTaskFailure: Option[() => Unit]) {

    var waiting: Seq[Task[?]] = tasks

    private val queuedSteps = mutable.Queue.empty[() => Unit]

    private var unfinishedSteps: Int = 0

    private var outcomes: Map[Task[?], TaskOutcome] = Map.empty

    private var fatalError: Option[Throwable] = None

    def run(task: Task[?]): Unit = {
      require(waiting.contains(task), s"$task is not waiting")
      queueStep(Seq(task))(() => valueOf(task))
    }

    def fail(task: Task[?], error: String): Unit = {
      val failedTasks = waiting.filter(isOrDependsOn(_, task))
      require(failedTasks.nonEmpty && !outcomes.contains(task), s"$task has run, or no waiting task depends on it")
      queueStep(failedTasks)(() => end(task, TaskOutcome.Failed(error)))
    }

    private def isOrDependsOn(task: Task[?], dependency: Task[?]): Boolean =
      UpstreamTasks.atOrUpstreamOf[Task[?]](Seq(task), _.inputs).contains(dependency)

    private def queueStep(tasksOfStep: Seq[Task[?]])(step: () => Unit): Unit = {
      waiting = waiting.filterNot(tasksOfStep.contains)
      queuedSteps.enqueue(step)
      unfinishedSteps += 1
    }

    /** Starts each step on its own thread, which inherits the caller's output streams, until no task is waiting. */
    @tailrec
    def awaitEnd(): Either[Throwable, EvaluatedTasks[Task[?]]] = {
      threads.waitUntil(queuedSteps.nonEmpty || (waiting.isEmpty && unfinishedSteps == 0))
      threads.locked(queuedSteps.removeHeadOption()) match {
        case Some(step) =>
          threads.start("in-memory task", onEnd = unfinishedSteps -= 1)(step())
          awaitEnd()
        case None =>
          threads.locked(fatalError.toLeft(new EvaluatedTasks[Task[?]](outcomes, _.inputs, nameOf)))
      }
    }

    /** Returns the task's value, or `None` if the task or a task that it depends on failed. */
    private def valueOf(task: Task[?]): Option[Any] =
      threads.locked(outcomes.get(task)).orElse(runAfterInputs(task)).collect { case TaskOutcome.Succeeded(value) => value }

    private def runAfterInputs(task: Task[?]): Option[TaskOutcome] = {
      val inputs = task.inputs.map(valueOf)
      val outcome = if (inputs.forall(_.nonEmpty)) outcomeOf(task, inputs.flatten.toIndexedSeq) else None
      outcome.foreach(end(task, _))
      outcome
    }

    private def outcomeOf(task: Task[?], inputs: IndexedSeq[Any]): Option[TaskOutcome] =
      try {
        task.evaluate(new SampleTaskCtx(dest, args = inputs, log = logger)) match {
          case Result.Success(value) => Some(TaskOutcome.Succeeded(value))
          case failure: Result.Failure => Some(TaskOutcome.Failed(failure.error))
        }
      } catch {
        // As in Mill, a `LinkageError` fails the task, but any other fatal error fails the whole evaluation.
        case failure @ (NonFatal(_) | _: LinkageError) => Some(TaskOutcome.Failed(ThrownException.errorOf(failure)))
        case fatal: Throwable =>
          threads.locked { fatalError = Some(fatal) }
          None
      }

    private def end(task: Task[?], outcome: TaskOutcome): Unit = {
      threads.locked { outcomes = outcomes.updated(task, outcome) }
      outcome match {
        case TaskOutcome.Failed(_) => onTaskFailure.foreach(_())
        case TaskOutcome.Succeeded(_) => ()
      }
    }
  }
}
