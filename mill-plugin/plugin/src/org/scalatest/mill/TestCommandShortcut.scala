package org.scalatest.mill

import mill.api.DefaultTaskModule
import mill.api.Evaluator
import mill.api.Task
import org.scalatest.mill.Scalatest.Consolidation.Arguments

import scala.quoted.*

/**
 * Makes a module a test command shortcut: a `mill` command naming only the module, such as `mill integrationTests`,
 * runs the test command with the module's `arguments`. The test command keeps its module folders under `modules/`
 * in the module's folder in Mill's output folder, such as `out/integrationTests/modules/`.
 *
 * A test command shortcut reserves two names: `modules`, the folder where the test command keeps its module folders,
 * and `consolidated`, for the files that an `-f` without a path writes in the module's folder. A module that has a
 * member of either name, of any kind, does not compile. That includes a child module, a task, and a command with or
 * without parameters, declared in the module or in a trait it mixes in.
 *
 * A test module cannot be a test command shortcut.
 */
trait TestCommandShortcut(using TestCommandShortcut.ReservedNamesAbsent) extends DefaultTaskModule {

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
}

object TestCommandShortcut {

  /**
   * Shows that a test command shortcut has no member with a reserved name. The compiler gives one to each module
   * that mixes in `TestCommandShortcut`, and fails to compile a module that has such a member.
   */
  final class ReservedNamesAbsent private ()

  object ReservedNamesAbsent {

    /** The value that the compiler's check gives a module that passes it. */
    val checked: ReservedNamesAbsent = new ReservedNamesAbsent()

    // A member declaration cannot reserve a name: a method with parameters overloads any member of the same name. So
    // the check reads the module's declarations as the compiler gives the module this value.
    inline given checkedByTheCompiler: ReservedNamesAbsent = ${ check }

    private val reservedNames: Set[String] = Set("modules", "consolidated")

    private def check(using quotes: Quotes): Expr[ReservedNamesAbsent] = {
      import quotes.reflect.*

      def enclosingClass(symbol: Symbol): Symbol = if (symbol.isClassDef) symbol else enclosingClass(symbol.owner)

      val shortcut = enclosingClass(Symbol.spliceOwner)
      val traitAndItsParents = TypeRepr.of[TestCommandShortcut].baseClasses.toSet
      for {
        owner <- shortcut.typeRef.baseClasses.filterNot(traitAndItsParents.contains)
        member <- owner.declarations
        if reservedNames.contains(member.name)
      } report.error(
        s"A test command shortcut cannot have a member named ${member.name}: TestCommandShortcut reserves the name",
        member.pos.getOrElse(Position.ofMacroExpansion)
      )
      '{ ReservedNamesAbsent.checked }
    }
  }
}
