package org.scalatest.mill

import java.io.PrintStream
import java.nio.charset.Charset
import java.time.Instant
import mill.api.BuildCtx
import mill.api.BuildInfo
import mill.api.Evaluator
import mill.api.Result
import mill.api.SystemStreams
import mill.api.SystemStreamsUtils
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
      new MillTestCommandBuild(evaluator, ctx, systemProperty, capture),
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

  // The test command's own output reaches:
  // - `System.out` and `System.err`, which write to `SystemStreams.current`;
  // - Scala's `println`, which writes to `Console`;
  // - a subprocess started with `os.Inherit`, which writes to `os.Inherit`.
  // `SystemStreamsUtils.withStreams` binds all three for this thread and the threads it starts, as Mill's executor binds
  // them for work submitted from this thread. `System.setOut` is not used, because it would capture every thread in
  // Mill's JVM.
  private[mill] def withOwnStreamsCaptured[A](capture: TaskOutputCapture, originalStreams: SystemStreams)(body: => A): A = {
    val charset = Charset.defaultCharset()
    val lineText = new TaskLineText(charset)
    val ownStdout = new TestCommandStream(LineStream.Stdout, lineText, capture)
    val ownStderr = new TestCommandStream(LineStream.Stderr, lineText, capture)
    val ownStreams = new SystemStreams(new PrintStream(ownStdout, false, charset), new PrintStream(ownStderr, false, charset), originalStreams.in)
    try {
      SystemStreamsUtils.withStreams(ownStreams)(body)
    } finally {
      ownStdout.end()
      ownStderr.end()
    }
  }
}
