package org.scalatest.mill.workers

import mill.api.{Logger, TaskCtx}
import mill.scalatest.TickerDroppingLogger
import org.scalatest.mill.output.RunnerOutputCapture

import java.io.PrintStream
import scala.concurrent.Future

/**
 * The context Mill starts one test worker in.
 *
 * @param ctx     the context of the task that runs the module's tests
 * @param output  the capture that takes the output of the worker's process
 * @param onStart called on the thread that starts the worker's process, before the process starts
 */
private[mill] final class WorkerTaskCtx(
  ctx:     TaskCtx,
  output:  RunnerOutputCapture,
  onStart: () => Unit,
) extends DelegatingTaskCtx(ctx) {

  override val log: Logger = new TickerDroppingLogger(ctx.log)

  override val fork: TaskCtx.Fork.Api = new TaskCtx.Fork.Api {

    def blocking[T](t: => T): T = ctx.fork.blocking(t)

    def await[T](t: Future[T]): T = ctx.fork.await(t)

    def awaitAll[T](t: Seq[Future[T]]): Seq[T] = ctx.fork.awaitAll(t)

    // Mill sets `os.Inherit` around each async body it runs, so only a value set inside the body reaches the worker.
    def async[T](dest: os.Path, key: String, message: String, priority: Int)(t: Logger => T)(using forkingCtx: TaskCtx): Future[T] =
      ctx.fork.async(dest, key, message, priority)(logger => runOnThisThread(t(logger)))(using forkingCtx)
  }

  /** Start the worker in `body`, without forking a thread for it. */
  def runOnThisThread[T](body: => T): T = {
    onStart()
    os.Inherit.out.withValue(writingTo(output.stdout)) {
      os.Inherit.err.withValue(writingTo(output.stderr)) {
        body
      }
    }
  }

  private def writingTo(stream: PrintStream): os.ProcessOutput =
    os.ProcessOutput.ReadBytes((bytes, length) => stream.write(bytes, 0, length))
}
