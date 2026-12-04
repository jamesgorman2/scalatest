package org.scalatest.mill

import java.time.Instant
import mill.api.BuildCtx
import mill.api.BuildInfo
import mill.api.Evaluator
import mill.api.Result
import mill.api.TaskCtx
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
    val console: TaskOutputConsole = (_, taskWrite) =>
      taskWrite.stream match {
        case LineStream.Stdout => stdout.write(taskWrite.bytes.toArray)
        case LineStream.Stderr => ctx.log.streams.err.write(taskWrite.bytes.toArray)
      }
    val testCommandRun = new TestCommandRun(
      new MillTestCommandBuild(evaluator, ctx, systemProperty),
      new TaskOutputCapture(console),
      BuildCtx.workspaceRoot.toNIO,
      ConsolidatedOutputFile(_, _),
      module => ModuleFolder.cleared((ctx.dest / os.up / "modules").toNIO, module),
      line => stdout.println(line),
      BuildTool("Mill", BuildInfo.millVersion),
      System.lineSeparator(),
      now
    )
    testCommandRun.execute(arguments).fold(failure => Result.Failure(failure.message), _ => Result.Success(()))
  }
}
