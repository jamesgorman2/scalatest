package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.mill.Scalatest.Consolidation.Arguments

private[mill] final case class NamedArgumentValue(name: ArgumentValueName, arguments: Arguments) {

  def changed(call: Arguments => Arguments): NamedArgumentValue = copy(arguments = call(arguments))

  /** An `-f` without a path names a file in the shortcut's own folder in the workspace's `out` folder. */
  def runAsShortcutOver(modules: SampleJvmModules): Either[TestCommandFailure, Unit] =
    modules.testCommand.execute(arguments.forTestCommand(NamedArgumentValue.shortcutFolderOf(name))*)
}

private[mill] object NamedArgumentValue {

  def shortcutFolderOf(shortcut: ArgumentValueName): Path = TestCommandUnderTest.workspaceRoot.resolve("out").resolve(shortcut.value)
}
