package org.scalatest.mill

import org.scalatest.GivenWhenThen

private[mill] trait CheckingSteps { this: GivenWhenThen =>

  protected def whenCheckingWritesTheLine(world: TaskOutputWorld, module: String, line: String): Unit = {
    When(s"checking `$module` writes the line `$line`")
    world.checkingWrites(module, line)
  }
}
