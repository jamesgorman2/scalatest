package org.scalatest.mill.workers

import mill.api.{Logger, TaskCtx}
import mill.scalatest.TickerDroppingLogger
import org.scalatest.mill.output.RunnerOutputCapture

import java.io.PrintStream
import scala.concurrent.{ExecutionContext, Future}
import scala.util.control.NoStackTrace

/**
 * The context in which Mill starts one test worker.
 *
 * @param ctx          the context of the task that runs the module's tests
 * @param output       captures the output of the worker's process
 * @param requestStart returns true if the worker is allowed to start. Called on the thread that starts the worker's
 *                     process, before the process starts.
 */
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

  /** Returns the exit of the worker that `launch` starts in this context, or `NotStarted` if `requestStart` returned false. */
  def exitOrNotStarted(launch: => Future[WorkerExit]): Future[WorkerExit] =
    try {
      launch.recover { case _: StartNotAllowed => WorkerExit.NotStarted }(using ExecutionContext.parasitic)
    } catch {
      case _: StartNotAllowed => Future.successful(WorkerExit.NotStarted)
    }

  /**
   * Starts the worker in `body` on the calling thread. Call this method inside `exitOrNotStarted`, which handles the
   * exception that it throws if the worker is not allowed to start.
   */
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
