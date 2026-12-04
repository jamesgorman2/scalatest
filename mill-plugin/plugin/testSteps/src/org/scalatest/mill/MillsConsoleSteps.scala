package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should

private[mill] trait MillsConsoleSteps { this: GivenWhenThen & should.Matchers =>

  protected def millsConsoleShouldShowTheLine(keyword: String => Unit, world: MillsConsoleDriver, line: String): Unit = {
    keyword(s"Mill's console should show the line `$line`")
    world.millsConsoleLines should contain(line)
  }

  protected def millsConsoleShouldNotShowTheLine(keyword: String => Unit, world: MillsConsoleDriver, line: String): Unit = {
    keyword(s"Mill's console should not show the line `$line`")
    world.millsConsoleLines should not contain line
  }

  protected def millsConsoleShouldNotShowTheLineOutsideTheConsolidatedOutput(keyword: String => Unit, world: MillsConsoleDriver, line: String): Unit = {
    keyword(s"Mill's console should not show the line `$line` outside the consolidated output")
    world.millsConsoleLines should not contain line
  }
}
