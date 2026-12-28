package org.scalatest.mill.modules

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.{ConsolidatedTestResultState, ModuleResultState}

extension (state: ConsolidatedTestResultState) {

  private[mill] def moduleNamed(name: ModuleName): Option[ModuleResultState] = state.modules.find(_.name == name)
}
