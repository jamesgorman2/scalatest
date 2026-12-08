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
      TestCommand.run(evaluator, Task.ctx())(arguments.forTestCommand)
    }

  // Final and declared without `override`, so that a module mixing in a test module trait, whose default task is
  // `testForked`, fails to compile in either order.
  final def defaultTask(): String = "runTestCommand"

  /**
   * Reserves the name `modules`, the folder where the test command keeps its module folders. A child module, a task
   * that is not a command, or a command without parameters, named `modules` does not compile. A command that takes
   * parameters overloads this member and compiles.
   */
  final def modules: Unit = ()

  /**
   * Reserves the name `consolidated` for the files that an `-f` without a path writes in this module's folder. A child
   * module, a task that is not a command, or a command without parameters, named `consolidated` does not compile. A command that takes
   * parameters overloads this member and compiles.
   */
  final def consolidated: Unit = ()
}
