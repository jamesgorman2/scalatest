package org.scalatest.mill

import org.scalatest.consolidation.ModuleName

private[mill] object TestModuleRuns {

  def of(moduleName: ModuleName, gate: ModuleRunGate): ModuleRun[Unit] =
    new ModuleRun(RunnableModule((), moduleName, RunArguments.from(Nil, Nil), TestCommandUnderTest.modulesFolder.resolve(moduleName.value)), gate)
}
