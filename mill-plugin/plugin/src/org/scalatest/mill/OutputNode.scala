package org.scalatest.mill

import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName

/** The node of the consolidated output that a task's output is captured against. */
private[mill] enum OutputNode {
  case Module(name: ModuleName)
  case Root

  def addTo(consolidation: Consolidation, capturedLines: Seq[CapturedLine]): Unit =
    this match {
      case Module(module) => capturedLines.foreach(consolidation.addModuleOutput(module, _))
      case Root => capturedLines.foreach(consolidation.addRootOutput)
    }
}
