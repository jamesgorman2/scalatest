package org.scalatest.mill

import org.scalatest.arguments.Arguments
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
}
