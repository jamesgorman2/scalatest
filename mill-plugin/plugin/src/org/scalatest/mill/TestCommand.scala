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
    val lineText = new TaskLineText(Charset.defaultCharset())
    withOwnStreamsCaptured(capture, lineText, originalStreams) { passPartialLines =>
      new TestCommandRun(
        new MillTestCommandBuild(evaluator, ctx, systemProperty, capture, lineText),
        capture,
        passPartialLines,
        BuildCtx.workspaceRoot.toNIO,
        ConsolidatedOutputFile(_, _),
        module => ModuleFolder.cleared((ctx.dest / os.up / "modules").toNIO, module),
        line => stdout.println(line),
        BuildTool("Mill", BuildInfo.millVersion),
        System.lineSeparator(),
        now
      ).execute(arguments)
    }.fold(failure => Result.Failure(failure.message), _ => Result.Success(()))
  }

  // The test command's own output reaches:
  // - `System.out` and `System.err`, which write to `SystemStreams.current`;
  // - Scala's `println`, which writes to `Console`;
  // - a subprocess started with `os.Inherit`, which writes to `os.Inherit`.
  // `SystemStreamsUtils.withStreams` binds all three for this thread and the threads it starts, as Mill's executor binds
  // them for work submitted from this thread. `System.setOut` is not used, because it would capture every thread in
  // Mill's JVM.
  //
  // `body` is given the function that passes on both streams' partial lines.
  private[mill] def withOwnStreamsCaptured[A](capture: TaskOutputCapture, lineText: TaskLineText, originalStreams: SystemStreams)(body: (() => Unit) => A): A = {
    val ownStdout = new TestCommandStream(LineStream.Stdout, lineText, capture)
    val ownStderr = new TestCommandStream(LineStream.Stderr, lineText, capture)
    val ownStreams = new SystemStreams(
      new PrintStream(ownStdout, false, lineText.charset),
      new PrintStream(ownStderr, false, lineText.charset),
      originalStreams.in
    )
    val passPartialLines = () => {
      ownStdout.passPartialLine()
      ownStderr.passPartialLine()
    }
    try {
      SystemStreamsUtils.withStreams(ownStreams)(body(passPartialLines))
    } finally {
      ownStdout.end()
      ownStderr.end()
    }
  }
}
