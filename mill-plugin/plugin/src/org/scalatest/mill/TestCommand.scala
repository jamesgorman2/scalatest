package org.scalatest.mill

import java.nio.charset.Charset
import java.time.Instant
import mill.api.BuildCtx
import mill.api.BuildInfo
import mill.api.Evaluator
import mill.api.Result
import mill.api.Task
import mill.api.TaskCtx
import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.Consolidation
import scala.concurrent.duration.DurationInt

/** The Mill build that the test command runs in. */
private[mill] final class TestCommand private (evaluator: Evaluator, ctx: TaskCtx, systemProperty: String => Option[String])
    extends TestCommandBuild[SelectedTestModule] {

  // Fail-fast off lets every module's tests run, whatever happens to the others' tasks.
  private lazy val failFastOffEvaluator: Evaluator = FailFastOffEvaluator.from(evaluator)

  def select(moduleSelectors: Seq[ModuleSelectorArgument]): Either[TestCommandFailure, SelectedModules[SelectedTestModule]] =
    ModuleSelection
      .from(evaluator, moduleSelectors)
      .map(selection => SelectedModules(selection.modules.map(module => SelectedModule(module, module.name, module.isJvm)), selection.moduleSelectors))

  def check(modules: Seq[SelectedModule[SelectedTestModule]]): SelectedModule[SelectedTestModule] => Either[String, ModuleCheck] = {
    val checkTasks = modules.map(module => module -> ModuleCheckTask.of(module.handle)).toMap
    val checkResults = EvaluatedTasks.of(failFastOffEvaluator.execute(modules.map(checkTasks), logger = ctx.log))
    module => checkResults.valueOrFailure(checkTasks(module))
  }

  def run(
      modules: Seq[RunnableModule[SelectedTestModule]],
      classGlobs: Seq[ClassGlob],
      consolidation: Consolidation
  ): RunnableModule[SelectedTestModule] => Option[String] = {
    val workerCharset = OutputCapture.workerCharset(systemProperty)
    val runTasks = modules.map(module => module -> moduleRunTask(module, classGlobs, consolidation, workerCharset)).toMap
    val runResults = EvaluatedTasks.of(failFastOffEvaluator.execute(modules.map(runTasks), logger = ctx.log))
    module => runResults.valueOrFailure(runTasks(module)).left.toOption
  }

  // Mill's filesystem checker refuses writes outside this task's `dest`, such as to the files the -f arguments name.
  def allowingWritesAnywhere[A](write: => A): A = BuildCtx.withFilesystemCheckerDisabled(write)

  // Each module's tests run in this task's body, downstream of only that module's inputs, so they start once that
  // module's inputs are evaluated.
  private def moduleRunTask(
      runnable: RunnableModule[SelectedTestModule],
      classGlobs: Seq[ClassGlob],
      consolidation: Consolidation,
      workerCharset: Charset
  ): Task[Unit] = {
    val inputsTask = JvmTestModuleInputs.task(runnable.module.handle.testModule)
    val moduleFolder = os.Path(runnable.folder)
    Task.Anon {
      val inputs = inputsTask()
      val taskCtx = Task.ctx()
      val moduleRun = new JvmTestModuleRun(
        runnable.name,
        inputs.workerSettings(taskCtx.jobs),
        runnable.runArguments,
        classGlobs,
        runnable.folder,
        new MillWorkerLauncher(inputs, runnable.runArguments, classGlobs, moduleFolder, taskCtx, ctx.log),
        workerCharset,
        EventLogFile.at,
        ProcessExit.hasExited(ProcessExit.processHandleLookup),
        10.millis,
        JvmTestModuleRun.filesystemIgnoresCase
      )
      // Mill's filesystem checker refuses this task's writes to the module folder, as an anonymous task has no `dest`.
      // Workers forked inside the block run with the checker off too.
      BuildCtx.withFilesystemCheckerDisabled {
        moduleRun.execute(consolidation)
      }
    }
  }
}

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
      new TestCommand(evaluator, ctx, systemProperty),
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
