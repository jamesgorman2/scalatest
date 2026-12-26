package org.scalatest.mill

import mill.api.Logger
import mill.api.TaskCtx
import scala.concurrent.Await
import scala.concurrent.ExecutionContext
import scala.concurrent.Future
import scala.concurrent.duration.Duration

/**
 * Record the directory of each forked body.
 *
 * @param runsBodies whether to run each body, on another thread. Where not, each gives a failed future.
 */
private[mill] final class RecordingFork(runsBodies: Boolean = false) extends TaskCtx.Fork.Api {

  @volatile var forkedDirectories: Vector[os.Path] = Vector.empty

  def blocking[T](t: => T): T = t

  def await[T](t: Future[T]): T = Await.result(t, Duration.Inf)

  def awaitAll[T](t: Seq[Future[T]]): Seq[T] = t.map(await(_))

  def async[T](dest: os.Path, key: String, message: String, priority: Int)(t: Logger => T)(using ctx: TaskCtx): Future[T] = {
    forkedDirectories :+= dest
    if (runsBodies)
      Future(t(ctx.log))(using ExecutionContext.global)
    else
      Future.failed(new IllegalStateException(s"the body forked in $dest does not run"))
  }
}
