package org.scalatest.mill

import org.scalatest.GivenWhenThen

private[mill] trait CheckingSteps { this: GivenWhenThen =>

  protected def checkingWroteTheLine(keyword: String => Unit, world: CheckOutputWorld, module: String, line: String): Unit = {
    keyword(s"checking `$module` wrote the line `$line`")
    world.addCheckWrite(module, line)
  }

  protected def whenCheckingWritesTheLine(world: CheckOutputWorld, module: String, line: String): Unit = {
    When(s"checking `$module` writes the line `$line`")
    world.evaluateScalatestTestWhoseCheckWrites(module, line)
  }

  protected def whenScalatestTestStopsBeforeTheConsolidationStarts(world: CheckOutputWorld): Unit = {
    When("`scalatest/test` stops before the consolidation starts")
    world.evaluateScalatestTestThatStopsBeforeTheConsolidationStarts()
  }
}
