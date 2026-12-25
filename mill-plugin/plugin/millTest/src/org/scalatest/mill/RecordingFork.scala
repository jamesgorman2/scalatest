package org.scalatest.mill

import mill.api.Logger
import mill.api.TaskCtx
import scala.concurrent.Await
import scala.concurrent.Future
import scala.concurrent.duration.Duration

/** Record the directory of each forked body, and give a failed future without running the body. */
private[mill] final class RecordingFork extends TaskCtx.Fork.Api {

  @volatile var forkedDirectories: Vector[os.Path] = Vector.empty

  def blocking[T](t: => T): T = t

  def await[T](t: Future[T]): T = Await.result(t, Duration.Inf)

  def awaitAll[T](t: Seq[Future[T]]): Seq[T] = t.map(await(_))

  def async[T](dest: os.Path, key: String, message: String, priority: Int)(t: Logger => T)(using ctx: TaskCtx): Future[T] = {
    forkedDirectories :+= dest
    Future.failed(new IllegalStateException(s"the body forked in $dest does not run"))
  }
}
