package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should

private[mill] trait TestCommandStreamsSteps extends ConsolidationSteps with CompilingSteps with MillsConsoleSteps { this: GivenWhenThen & should.Matchers =>

  protected def priyaIsCompilingOnTheSameCommandLine(keyword: String => Unit, world: TestCommandStreamsWorld, module: String, testModule: String): Unit = {
    keyword(s"Priya is compiling `$module` on the same `mill` command line as the test command on `$testModule`")
    world.compileOnTheSameCommandLine(module)
  }
}
