package org.scalatest.mill.modules

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder

private[mill] final case class ModuleStartFailure(module: ModuleName, message: String) {

  /** End the module in the consolidation with this failure. */
  def attachTo(consolidation: ConsolidatedTestResultStateBuilder): Unit = consolidation.module(module).failedToStart(message)

  def lines: Seq[String] = s"${module.displayName}:" +: message.linesIterator.map("  " + _).toSeq
}

private[mill] object ModuleStartFailure {

  /** The failure of a module whose tests did not start because Mill's evaluation threw an error. */
  def causedByRootFailure(module: ModuleName): ModuleStartFailure =
    ModuleStartFailure(module, "the tests did not run, because of a failure attached to the root")
}
