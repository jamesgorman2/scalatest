package org.scalatest.mill

import org.scalatest.GivenWhenThen

private[mill] trait CheckingSteps { this: GivenWhenThen =>

  protected def checkingWroteTheLine(keyword: String => Unit, world: CheckOutputWorld, module: String, line: String): Unit = {
    keyword(s"checking `$module` wrote the line `$line`")
    world.addCheckWrite(module, line)
  }

  protected def whenCheckingWritesTheLine(world: CheckOutputWorld, module: String, line: String): Unit = {
    When(s"checking `$module` writes the line `$line`")
    world.runTestCommandWhoseCheckWrites(module, line)
  }

  protected def whenTheTestCommandStopsBeforeTheConsolidationStarts(world: CheckOutputWorld): Unit = {
    When("the test command stops before the consolidation starts")
    world.runTestCommandThatStopsBeforeTheConsolidationStarts()
  }
}
