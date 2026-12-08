package org.scalatest.mill

import mill.api.DefaultTaskModule
import mill.api.Evaluator
import mill.api.Task
import org.scalatest.mill.Scalatest.Consolidation.Arguments

/**
 * Makes a module a test command shortcut: a `mill` command naming only the module, such as `mill integrationTests`,
 * runs the test command with the module's `arguments`. The test command keeps its module folders under `modules/`
 * in the module's folder in Mill's output folder, such as `out/integrationTests/modules/`.
 *
 * A test module cannot be a test command shortcut.
 */
trait TestCommandShortcut extends DefaultTaskModule {

  /** The test command's arguments, as a chain of calls that starts at `Scalatest.Consolidation.select`. */
  def arguments: Arguments

  /** Runs the test command with `arguments`. */
  def runTestCommand(evaluator: Evaluator): Task.Command[Unit] =
    Task.Command(exclusive = true) {
      val ctx = Task.ctx()
      TestCommand.run(evaluator, arguments.forTestCommand((ctx.dest / os.up).toNIO), ctx)
    }

  // Final and declared without `override`, so that a module mixing in a test module trait, whose default task is
  // `testForked`, fails to compile in either order.
  final def defaultTask(): String = "runTestCommand"

  /**
   * Reserves the name `modules` for the folder, in this module's folder, where the test command keeps its module
   * folders. A child module or task named `modules` does not compile.
   */
  final def modules: Unit = ()

  /**
   * Reserves the name `consolidated` for the files that an `-f` without a path writes in this module's folder. A child
   * module or task named `consolidated` does not compile.
   */
  final def consolidated: Unit = ()
}
