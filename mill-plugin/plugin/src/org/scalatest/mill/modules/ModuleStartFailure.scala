package org.scalatest.mill.modules

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidationStateBuilder

private[mill] final case class ModuleStartFailure(module: ModuleName, message: String) {

  /** End the module in the consolidation with this failure. */
  def attachTo(consolidation: ConsolidationStateBuilder): Unit = consolidation.module(module).failedToStart(message)

  def lines: Seq[String] = s"${module.displayName}:" +: message.linesIterator.map("  " + _).toSeq
}

private[mill] object ModuleStartFailure {

  /** The failure of a module that fail-fast stopped, where a check or run of another module failed. */
  def notRun(module: ModuleName): ModuleStartFailure =
    ModuleStartFailure(module, "the tests did not run, because another module failed")

  /** The failure of a module whose tests never started, where Mill's evaluation threw. */
  def notRunAfterRootFailure(module: ModuleName): ModuleStartFailure =
    ModuleStartFailure(module, "the tests did not run, because of a failure attached to the root")
}
