package org.scalatest.mill

import org.scalatest.GivenWhenThen

private[mill] trait SameCommandLineSteps { this: GivenWhenThen =>

  protected def priyaIsCompilingOnTheSameCommandLine(keyword: String => Unit, world: TestCommandStreamsWorld, module: String, testModule: String): Unit = {
    keyword(s"Priya is compiling `$module` on the same `mill` command line as `scalatest/test` on `$testModule`")
    world.compileOnTheSameCommandLine(module)
  }
}
