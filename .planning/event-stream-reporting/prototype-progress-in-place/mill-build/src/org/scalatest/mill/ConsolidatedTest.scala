package org.scalatest.mill

import mill.api.DefaultTaskModule
import mill.api.Evaluator
import mill.api.Task
import org.scalatest.arguments.Arguments as ScalaTestArguments
import org.scalatest.mill.Scalatest.Consolidation.Arguments
import org.scalatest.mill.arguments.ConsolidationArguments
import org.scalatest.mill.command.ScalatestCommand

/**
 * A module that runs `scalatest/test` with its own `arguments` when `mill` is given its name.
 *
 * A test module cannot be a `ConsolidatedTest` module.
 */
trait ConsolidatedTest extends DefaultTaskModule {

  /**
   * The arguments of `scalatest/test`
   */
  def arguments: Arguments

  def runScalatest(evaluator: Evaluator): Task.Command[Unit] =
    Task.Command(exclusive = true) {
      val ctx = Task.ctx()
      ScalatestCommand.run(evaluator, ctx)(resolvedArguments(moduleOutputDirectory = ctx.dest / os.up))
    }

  private def resolvedArguments(
    moduleOutputDirectory: os.Path
  ): Either[ScalatestCommandException, (ConsolidationArguments, ScalaTestArguments.Parsed)] =
    try {
      Right(arguments.argumentsResolvedWith(moduleOutputDirectory))
    } catch {
      case exception: ScalatestCommandException => Left(exception)
    }

  // Final and declared without `override`, so that a module mixing in a test module trait, whose default task is
  // `testForked`, fails to compile in either order.
  final def defaultTask(): String = "runScalatest"

  /**
   * Reserve the name `consolidated` for the files that an `-f` without a path writes in this module's folder. A
   * child module, task or command named `consolidated` does not compile, unless it is a command that takes parameters
   * and so overloads this member.
   */
  final def consolidated: Unit = ()
}
