package org.scalatest.mill

import mill.api.Logger
import mill.api.TaskCtx
import scala.concurrent.Await
import scala.concurrent.ExecutionContext
import scala.concurrent.Future
import scala.concurrent.duration.Duration

/** What becomes of a job that is forked in a `RecordingFork`. */
private[mill] enum ForkedJob {
  case Fails
  case RunsItsBody
  /**
   * The body does not run. The job ends when `result` does, on a thread of its own, and gives the same value. That value must
   * have the type of the body's.
   */
  case EndsWith(result: Future[Any])
}

private[mill] final class RecordingFork(job: ForkedJob = ForkedJob.Fails) extends TaskCtx.Fork.Api {

  @volatile var forkedDirectories: Vector[os.Path] = Vector.empty

  def blocking[T](t: => T): T = t

  def await[T](t: Future[T]): T = Await.result(t, Duration.Inf)

  def awaitAll[T](t: Seq[Future[T]]): Seq[T] = t.map(await(_))

  def async[T](dest: os.Path, key: String, message: String, priority: Int)(t: Logger => T)(using ctx: TaskCtx): Future[T] = {
    forkedDirectories :+= dest
    job match {
      case ForkedJob.Fails => Future.failed(new IllegalStateException(s"the body forked in $dest does not run"))
      case ForkedJob.RunsItsBody => Future(t(ctx.log))(using ExecutionContext.global)
      case ForkedJob.EndsWith(result) => result.map(_.asInstanceOf[T])(using ExecutionContext.global)
    }
  }
}
