package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector
import org.scalatest.consolidation.testresults.state.BuildTool
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder

/** The consolidation of an evaluation of `scalatest/test` whose module selectors each name one selected test module. */
private[mill] object SelectedModulesConsolidation {

  def moduleSelectorsOf(modules: Seq[ModuleName]): Vector[ModuleSelector] = modules.map(module => ModuleSelector(module.value, Vector(module))).toVector

  def start(modules: Seq[ModuleName]): ConsolidatedTestResultStateBuilder = start(moduleSelectorsOf(modules), BuildTool("Mill", "1.3.1"), () => Instant.EPOCH)

  def start(moduleSelectors: Seq[ModuleSelector], buildTool: BuildTool, now: () => Instant): ConsolidatedTestResultStateBuilder = {
    val consolidation = ConsolidatedTestResultStateBuilder.start(buildTool, now)
    moduleSelectors.foreach(consolidation.add)
    consolidation
  }
}
