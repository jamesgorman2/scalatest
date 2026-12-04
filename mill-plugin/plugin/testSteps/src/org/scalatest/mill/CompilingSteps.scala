package org.scalatest.mill

import org.scalatest.GivenWhenThen

private[mill] trait CompilingSteps { this: GivenWhenThen =>

  protected def whenCompilingWritesTheLine(world: TaskOutputDriver, module: String, line: String): Unit = {
    When(s"compiling `$module` writes the line `$line`")
    world.compilingWrites(module, Seq(line))
  }

  protected def whenCompilingLogsTheseLinesInOneWrite(world: TaskOutputDriver, module: String, lines: String*): Unit = {
    When((s"compiling `$module` logs these lines in one write:" +: lines.map(line => s"  $line")).mkString("\n"))
    world.compilingWrites(module, lines)
  }
}
