package org.scalatest.mill

import org.scalatest.consolidation.ModuleName

/** The node of the consolidated output that a task's output is captured against. */
private[mill] enum OutputNode {
  case Module(name: ModuleName)
  case Root
}
