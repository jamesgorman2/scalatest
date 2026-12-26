package org.scalatest.mill

import mill.api.Logger
import org.scalatest.arguments.Arguments
import org.scalatest.mill.evaluation.TaskEvaluator
import org.scalatest.mill.modules.ModuleRunChecker
import org.scalatest.mill.modules.RunnableModule
import org.scalatest.mill.modules.ScalaTestModule
import org.scalatest.mill.modules.SelectedModule
import org.scalatest.mill.output.ProgressWriters

private[mill] object SampleSelectedModule {

  /** Select a module of the build at `workspace`, with no test arguments and no progress output. */
  def of(module: ScalaTestModule, workspace: os.Path): SelectedModule =
    new SelectedModule.Impl(
      module,
      SelectedModule.Settings(Arguments.Parsed(), ProgressWriters(Nil), workspace / "modules", filesystemIgnoresCase = false)
    )

  /** Select a module as `of` does, and check it. */
  def readyToRun(module: ScalaTestModule, workspace: os.Path, taskEvaluator: TaskEvaluator): RunnableModule =
    new ModuleRunChecker(taskEvaluator).check(Seq(of(module, workspace)), _ => Logger.DummyLogger).toTry.get.runnable.head
}
