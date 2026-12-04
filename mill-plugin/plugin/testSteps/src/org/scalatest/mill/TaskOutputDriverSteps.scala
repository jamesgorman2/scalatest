package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should

private[mill] trait TaskOutputDriverSteps { this: GivenWhenThen & should.Matchers =>

  protected def theConsolidationIsOpen(keyword: String => Unit, world: TaskOutputDriver, module: String): Unit = {
    keyword(s"the consolidation of Priya's test command on `$module` is open")
    world.openConsolidationOn(module)
  }

  protected def whenCompilingWritesTheLine(world: TaskOutputDriver, module: String, line: String): Unit = {
    When(s"compiling `$module` writes the line `$line`")
    world.compilingWrites(module, Seq(line))
  }

  protected def millsConsoleShouldShowTheLine(keyword: String => Unit, world: TaskOutputDriver, line: String): Unit = {
    keyword(s"Mill's console should show the line `$line`")
    world.millsConsoleLines should contain(line)
  }
}
