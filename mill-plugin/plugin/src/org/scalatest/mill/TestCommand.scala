package org.scalatest.mill

import java.io.PrintStream
import java.nio.charset.Charset
import java.time.Instant
import mill.api.BuildCtx
import mill.api.BuildInfo
import mill.api.Evaluator
import mill.api.Result
import mill.api.SystemStreams
import mill.api.TaskCtx
import mill.scalatest.MillTaskOutputConsole
import org.scalatest.consolidation.BuildTool

private[mill] object TestCommand {

  def run(
      evaluator: Evaluator,
      arguments: Seq[String],
      ctx: TaskCtx,
      now: () => Instant,
      systemProperty: String => Option[String]
  ): Result[Unit] = {
    val stdout = ctx.log.streams.out
    val originalStreams = SystemStreams.current.value
    val capture = new TaskOutputCapture(new MillTaskOutputConsole(ctx.log, originalStreams))
    val testCommandRun = new TestCommandRun(
      new MillTestCommandBuild(evaluator, ctx, systemProperty),
      capture,
      BuildCtx.workspaceRoot.toNIO,
      ConsolidatedOutputFile(_, _),
      module => ModuleFolder.cleared((ctx.dest / os.up / "modules").toNIO, module),
      line => stdout.println(line),
      BuildTool("Mill", BuildInfo.millVersion),
      System.lineSeparator(),
      now
    )
    withOwnStreamsCaptured(capture, originalStreams) {
      testCommandRun.execute(arguments)
    }.fold(failure => Result.Failure(failure.message), _ => Result.Success(()))
  }

  // `System.out` and `System.err` write to `SystemStreams.current`, and Scala's `println` to `Console`. Both reach this
  // thread and the threads it starts, and Mill's executor runs work submitted from this thread under its `Console`.
  // `System.setOut` would capture every thread in Mill's JVM. `SystemStreamsUtils.withStreams` would also bind
  // `os.Inherit`, and so send a subprocess's output into the capture for the rest of the subprocess's life.
  private[mill] def withOwnStreamsCaptured[A](capture: TaskOutputCapture, originalStreams: SystemStreams)(body: => A): A = {
    val charset = Charset.defaultCharset()
    val lineText = new TaskLineText(charset)
    val ownStdout = new TestCommandStream(LineStream.Stdout, lineText, capture)
    val ownStderr = new TestCommandStream(LineStream.Stderr, lineText, capture)
    val ownStreams = new SystemStreams(new PrintStream(ownStdout, false, charset), new PrintStream(ownStderr, false, charset), originalStreams.in)
    try {
      SystemStreams.current.withValue(ownStreams) {
        Console.withOut(ownStreams.out) {
          Console.withErr(ownStreams.err)(body)
        }
      }
    } finally {
      ownStdout.end()
      ownStderr.end()
    }
  }
}
