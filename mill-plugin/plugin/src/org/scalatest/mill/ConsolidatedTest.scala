package org.scalatest.mill

import mill.api.DefaultTaskModule
import mill.api.Evaluator
import mill.api.Task
import org.scalatest.mill.Scalatest.Consolidation.Arguments

/**
 * Makes a module a `ConsolidatedTest` module: a `mill` command naming only the module, such as `mill integrationTests`,
 * runs `scalatest/test` with the module's `arguments`. `scalatest/test` keeps its module folders under `modules/` in
 * the module's folder in Mill's output folder, such as `out/integrationTests/modules/`.
 *
 * A test module cannot be a `ConsolidatedTest` module.
 */
trait ConsolidatedTest extends DefaultTaskModule {

  /** The arguments of `scalatest/test`, as a chain of calls that starts at `Scalatest.Consolidation.select`. */
  def arguments: Arguments

  /** Runs `scalatest/test` with `arguments`. */
  def runTestCommand(evaluator: Evaluator): Task.Command[Unit] =
    Task.Command(exclusive = true) {
      TestCommand.run(evaluator, Task.ctx())(arguments.forTestCommand)
    }

  // Final and declared without `override`, so that a module mixing in a test module trait, whose default task is
  // `testForked`, fails to compile in either order.
  final def defaultTask(): String = "runTestCommand"

  /**
   * Reserves the name `modules`, the folder where `scalatest/test` keeps its module folders. A child module, task or
   * command named `modules` does not compile, unless it is a command that takes parameters and so overloads this
   * member.
   */
  final def modules: Unit = ()

  /**
   * Reserves the name `consolidated` for the files that an `-f` without a path writes in this module's folder. A
   * child module, task or command named `consolidated` does not compile, unless it is a command that takes parameters
   * and so overloads this member.
   */
  final def consolidated: Unit = ()
}
