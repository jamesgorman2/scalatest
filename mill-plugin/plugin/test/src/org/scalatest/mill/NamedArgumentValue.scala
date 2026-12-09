package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.mill.Scalatest.Consolidation.Arguments

private[mill] final case class NamedArgumentValue(name: ArgumentValueName, arguments: Arguments) {

  def changed(call: Arguments => Arguments): NamedArgumentValue = copy(arguments = call(arguments))

  def runAsConsolidatedTestOver(modules: SampleJvmModules): Either[TestCommandFailure, Unit] =
    modules.testCommand.execute(arguments.forTestCommand(NamedArgumentValue.consolidatedTestFolderOf(name))*)
}

private[mill] object NamedArgumentValue {

  def consolidatedTestFolderOf(name: ArgumentValueName): Path = TestCommandUnderTest.workspaceRoot.resolve("out").resolve(name.value)
}
