package org.scalatest.mill.modules

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.{ConsolidationState, ModuleState}

extension (state: ConsolidationState) {

  private[mill] def moduleNamed(name: ModuleName): Option[ModuleState] = state.modules.find(_.name == name)
}
