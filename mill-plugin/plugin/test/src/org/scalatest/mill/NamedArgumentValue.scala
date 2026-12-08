package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.mill.Scalatest.Consolidation.Arguments

/**
 * An argument value under the name the build gives it. Run as a test command shortcut, it runs the test command over
 * sample JVM modules. An `-f` without a path names a file in the shortcut's own folder in the workspace's `out` folder.
 */
private[mill] final case class NamedArgumentValue(name: String, arguments: Arguments) {

  def changed(call: Arguments => Arguments): NamedArgumentValue = copy(arguments = call(arguments))

  def runAsShortcutOver(modules: SampleJvmModules): Either[TestCommandFailure, Unit] =
    modules.testCommand.execute(arguments.forTestCommand(NamedArgumentValue.shortcutFolderOf(name))*)
}

private[mill] object NamedArgumentValue {

  def shortcutFolderOf(name: String): Path = TestCommandUnderTest.workspaceRoot.resolve("out").resolve(name)
}
