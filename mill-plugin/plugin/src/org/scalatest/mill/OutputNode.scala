package org.scalatest.mill

import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName

/** The node of the consolidated output that a task's output is captured against. */
private[mill] enum OutputNode {
  case Module(name: ModuleName)
  case Root

  def addTo(consolidation: Consolidation, capturedLine: CapturedLine): Unit =
    this match {
      case Module(module) => consolidation.addModuleOutput(module, capturedLine)
      case Root => consolidation.addRootOutput(capturedLine)
    }
}
