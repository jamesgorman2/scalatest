package org.scalatest.mill.workers

import mill.api.{Logger, TaskCtx}
import mill.scalatest.TickerDroppingLogger
import org.scalatest.mill.output.RunnerOutputCapture

import java.io.PrintStream
import scala.concurrent.{ExecutionContext, Future}
import scala.util.control.NoStackTrace

/** The context in which Mill starts one test worker. */
private[mill] final class WorkerTaskCtx(
  ctx:          TaskCtx,
  output:       RunnerOutputCapture,
  requestStart: () => Boolean,
) extends DelegatingTaskCtx(ctx) {

  import WorkerTaskCtx.StartNotAllowed

  override val log: Logger = new TickerDroppingLogger(ctx.log)

  override val fork: TaskCtx.Fork.Api = new TaskCtx.Fork.Api {

    def blocking[T](t: => T): T = ctx.fork.blocking(t)

    def await[T](t: Future[T]): T = ctx.fork.await(t)

    def awaitAll[T](t: Seq[Future[T]]): Seq[T] = ctx.fork.awaitAll(t)

    // Mill sets `os.Inherit` around each async body it runs, so only a value set inside the body reaches the worker.
    def async[T](dest: os.Path, key: String, message: String, priority: Int)(t: Logger => T)(using forkingCtx: TaskCtx): Future[T] =
      ctx.fork.async(dest, key, message, priority)(logger => runOnThisThread(t(logger)))(using forkingCtx)
  }

  def exitOrNotStarted(launch: => Future[WorkerExit]): Future[WorkerExit] =
    try {
      launch.recover { case _: StartNotAllowed => WorkerExit.NotStarted }(using ExecutionContext.parasitic)
    } catch {
      case _: StartNotAllowed => Future.successful(WorkerExit.NotStarted)
    }

  /** Call this inside `exitOrNotStarted`, which handles the exception thrown if the worker is not allowed to start. */
  def runOnThisThread[T](body: => T): T = {
    if (!requestStart()) throw new StartNotAllowed
    os.Inherit.out.withValue(writingTo(output.stdout)) {
      os.Inherit.err.withValue(writingTo(output.stderr)) {
        body
      }
    }
  }

  private def writingTo(stream: PrintStream): os.ProcessOutput =
    os.ProcessOutput.ReadBytes((bytes, length) => stream.write(bytes, 0, length))
}

private[mill] object WorkerTaskCtx {

  // Mill chooses the result type of the code that starts a worker, so that code can only throw to report that the worker
  // did not start. This is not a `ControlThrowable`, because a `Future` would box one.
  private final class StartNotAllowed extends Exception("the worker is not allowed to start") with NoStackTrace
}
