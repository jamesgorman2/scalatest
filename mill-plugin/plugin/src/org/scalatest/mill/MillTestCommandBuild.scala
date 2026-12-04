package org.scalatest.mill

import java.nio.charset.Charset
import mill.api.BuildCtx
import mill.api.Evaluator
import mill.api.Task
import mill.api.TaskCtx
import mill.scalatest.CapturingLogger
import mill.scalatest.TickerDroppingLogger
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import scala.concurrent.duration.DurationInt

/** The Mill build that the test command runs in. */
private[mill] final class MillTestCommandBuild(
    evaluator: Evaluator,
    ctx: TaskCtx,
    systemProperty: String => Option[String],
    capture: TaskOutputCapture
) extends TestCommandBuild[MillTestModule] {

  import MillTestCommandBuild.*

  // Fail-fast off lets every module's tests run, whatever happens to the others' tasks.
  private lazy val failFastOffEvaluator: Evaluator = FailFastOffEvaluator.from(evaluator)

  private val lineText: TaskLineText = new TaskLineText(Charset.defaultCharset())

  private var checkedModules: Option[CheckedModules] = None

  def select(moduleSelectors: Seq[ModuleSelectorArgument]): Either[TestCommandFailure, SelectedModules[MillTestModule]] =
    MillModuleSelection.select(evaluator, moduleSelectors)

  // Mill names an anonymous task by its identity. Each module's goal tasks are therefore built once, here, so that the
  // check and run evaluations use the same tasks that `TaskNodes` holds.
  def check(modules: Seq[SelectedModule[MillTestModule]]): SelectedModule[MillTestModule] => Either[String, ModuleCheck] = {
    val goalTasks = modules.map(module => module -> GoalTasks(ModuleCheckTask.of(module.handle), JvmTestModuleInputs.task(module.handle))).toMap
    val taskNodes = new TaskNodes[Task[?]](goalTasks.map((module, tasks) => module.name -> tasks.all), _.inputs, task => TaskLabel(task.toString))
    checkedModules = Some(CheckedModules(goalTasks.map((module, tasks) => module.name -> tasks.inputs), taskNodes))
    resultsOf(modules, taskNodes)(module => goalTasks(module).check)
  }

  def run(
      moduleRuns: Seq[ModuleRun[MillTestModule]],
      classGlobs: Seq[ClassGlob],
      consolidation: Consolidation
  ): ModuleRun[MillTestModule] => Option[String] = {
    val checked = checkedModules.getOrElse(throw new IllegalStateException("the modules' tests are run before the modules are checked"))
    val workerCharset = OutputCapture.workerCharset(systemProperty)
    val runTasks = moduleRuns.map { moduleRun =>
      moduleRun -> moduleRunTask(moduleRun, checked.inputsTasks(moduleRun.module.name), classGlobs, consolidation, workerCharset)
    }.toMap
    // The lines Mill's test runner writes for a module outside any run are its run task's output.
    val taskNodes = checked.taskNodes.withRunTasks(runTasks.map((moduleRun, runTask) => moduleRun.module.name -> runTask))
    val runResults = resultsOf(moduleRuns, taskNodes)(runTasks)
    moduleRun => runResults(moduleRun).left.toOption
  }

  // Mill's filesystem checker refuses writes outside this task's `dest`, such as to the files the -f arguments name.
  def allowingWritesAnywhere[A](write: => A): A = BuildCtx.withFilesystemCheckerDisabled(write)

  // Mill numbers prompt keys from 1 in each evaluation, so each has its own `NestedTaskLines`.
  private def resultsOf[M, V](modules: Seq[M], taskNodes: TaskNodes[Task[?]])(taskOf: M => Task[V]): M => Either[String, V] = {
    val tasks = modules.map(module => module -> taskOf(module)).toMap
    val logger = new CapturingLogger(ctx.log, new NestedTaskLines(taskNodes, lineText, capture))
    val results = MillEvaluatedTasks.of(failFastOffEvaluator.execute(modules.map(tasks), logger = logger))
    module => results.valueOrFailure(tasks(module))
  }

  // Each module's tests run in this task's body, downstream of only that module's inputs, so they start once that
  // module's inputs are evaluated. Where the module run refuses its body, the task runs none of the module's tests and
  // succeeds.
  private def moduleRunTask(
      moduleRun: ModuleRun[MillTestModule],
      inputsTask: Task[JvmTestModuleInputs],
      classGlobs: Seq[ClassGlob],
      consolidation: Consolidation,
      workerCharset: Charset
  ): Task[Unit] = {
    val runnable = moduleRun.module
    val moduleFolder = os.Path(runnable.folder)
    Task.Anon {
      val inputs = inputsTask()
      val taskCtx = Task.ctx()
      moduleRun.enter {
        val jvmTestModuleRun = new JvmTestModuleRun(
          runnable.name,
          inputs.workerSettings(taskCtx.jobs),
          runnable.runArguments,
          classGlobs,
          runnable.folder,
          new MillWorkerLauncher(inputs, runnable.runArguments, classGlobs, moduleFolder, taskCtx, new TickerDroppingLogger(taskCtx.log)),
          workerCharset,
          EventLogFile.at,
          ProcessExit.hasExited(ProcessExit.processHandleLookup),
          10.millis,
          JvmTestModuleRun.filesystemIgnoresCase
        )
        // Mill's filesystem checker refuses this task's writes to the module folder, as an anonymous task has no `dest`.
        // Workers forked inside the block run with the checker off too.
        BuildCtx.withFilesystemCheckerDisabled {
          jvmTestModuleRun.execute(consolidation)
        }
      }
    }
  }
}

private object MillTestCommandBuild {

  private final case class GoalTasks(check: Task[ModuleCheck], inputs: Task[JvmTestModuleInputs]) {
    def all: Seq[Task[?]] = Seq(check, inputs)
  }

  private final case class CheckedModules(inputsTasks: Map[ModuleName, Task[JvmTestModuleInputs]], taskNodes: TaskNodes[Task[?]])
}
