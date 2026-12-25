package org.scalatest.mill

import org.scalatest.GivenWhenThen

private[mill] trait MillsDebugOutputSteps { this: GivenWhenThen =>

  protected def priyaIsRunningScalatestTestWithMillsDebugOutput(keyword: String => Unit, world: TaskOutputWorld, module: String, debugOutput: Boolean): Unit = {
    keyword(s"Priya is running `scalatest/test` on `$module` with Mill's debug output ${ if (debugOutput) "on" else "off" }")
    world.startScalatestTestOn(Seq(module), debugOutput)
  }

  protected def whenCompilingWritesTheDebugLine(world: TaskOutputWorld, module: String, line: String): Unit = {
    When(s"compiling `$module` writes the debug line `$line`")
    world.compilingWritesTheDebugLine(module, line)
  }
}
