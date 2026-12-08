package org.scalatest.mill

import java.io.PrintStream
import java.nio.charset.Charset
import java.nio.file.Path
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

  // `ownFolder` is the folder in Mill's output folder of the module whose command runs: the parent of the command's
  // `dest` folder. The module folders sit under `modules/` in it.
  def run(evaluator: Evaluator, ctx: TaskCtx)(argumentsIn: Path => Seq[String]): Result[Unit] = {
    val ownFolder = ctx.dest / os.up
    val arguments = argumentsIn(ownFolder.toNIO)
    val stdout = ctx.log.streams.out
    val originalStreams = SystemStreams.current.value
    val capture = new TaskOutputCapture(new MillTaskOutputConsole(ctx.log, originalStreams))
    val lineText = new TaskLineText(Charset.defaultCharset())
    withOwnStreamsCaptured(capture, lineText, originalStreams) { withPartialLinesPassed =>
      new TestCommandRun(
        new MillTestCommandBuild(evaluator, ctx, sys.props.get, capture, lineText),
        capture,
        withPartialLinesPassed,
        BuildCtx.workspaceRoot.toNIO,
        ConsolidatedOutputFile(_, _),
        module => ModuleFolder.cleared((ownFolder / "modules").toNIO, module),
        line => stdout.println(line),
        BuildTool("Mill", BuildInfo.millVersion),
        System.lineSeparator(),
        () => Instant.now()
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
  // `body` is given the function that passes on both streams' partial lines, then runs an action, as
  // `TestCommandStream.withPartialLinesPassed` does.
  private[mill] def withOwnStreamsCaptured[A](capture: TaskOutputCapture, lineText: TaskLineText, originalStreams: SystemStreams)(
      body: ([B] => (() => B) => B) => A
  ): A = {
    val ownStdout = new TestCommandStream(LineStream.Stdout, lineText, capture)
    val ownStderr = new TestCommandStream(LineStream.Stderr, lineText, capture)
    val ownStreams = new SystemStreams(
      new PrintStream(ownStdout, false, lineText.charset),
      new PrintStream(ownStderr, false, lineText.charset),
      originalStreams.in
    )
    val withPartialLinesPassed = [B] => (action: () => B) => TestCommandStream.withPartialLinesPassed(ownStdout, ownStderr)(action())
    try {
      SystemStreamsUtils.withStreams(ownStreams)(body(withPartialLinesPassed))
    } finally {
      ownStdout.end()
      ownStderr.end()
    }
  }
}
