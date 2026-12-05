package org.scalatest.mill

import org.scalatest.GivenWhenThen

private[mill] trait ConsolidationSteps { this: GivenWhenThen =>

  protected def theConsolidationIsOpen(keyword: String => Unit, world: TaskOutputDriver, module: String): Unit = {
    keyword(s"the consolidation of Priya's test command on `$module` is open")
    world.openConsolidationOn(module)
  }
}
