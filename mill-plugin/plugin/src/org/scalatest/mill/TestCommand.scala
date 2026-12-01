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
    val output = ctx.log.streams.out
    val testCommandRun = new TestCommandRun(
      new MillTestCommandBuild(evaluator, ctx, systemProperty),
      BuildCtx.workspaceRoot.toNIO,
      ConsolidatedOutputFile(_, _),
      module => ModuleFolder.cleared((ctx.dest / os.up / "modules").toNIO, module),
      line => output.println(line),
      BuildTool("Mill", BuildInfo.millVersion),
      System.lineSeparator(),
      now
    )
    testCommandRun.execute(arguments).fold(failure => Result.Failure(failure.message), _ => Result.Success(()))
  }
}
