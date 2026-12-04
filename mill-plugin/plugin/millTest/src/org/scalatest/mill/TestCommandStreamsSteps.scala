package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should

private[mill] trait TestCommandStreamsSteps { this: GivenWhenThen & should.Matchers =>

  protected def priyaNamedTheTaskOnTheSameCommandLine(keyword: String => Unit, world: TestCommandStreamsWorld, task: String, testModule: String): Unit = {
    keyword(s"Priya named the task `$task` on the same `mill` command line as the test command on `$testModule`")
    world.nameAnotherTask()
  }

  protected def theConsolidationIsOpen(keyword: String => Unit, world: TestCommandStreamsWorld, module: String): Unit = {
    keyword(s"the consolidation of Priya's test command on `$module` is open")
    world.openConsolidation()
  }

  protected def whenCompilingWritesTheLine(world: TestCommandStreamsWorld, module: String, line: String): Unit = {
    When(s"compiling `$module` writes the line `$line`")
    world.anotherTaskWritesWhileTheTestCommandRuns(line)
  }

  protected def millsConsoleShouldShowTheLine(keyword: String => Unit, world: TestCommandStreamsWorld, line: String): Unit = {
    keyword(s"Mill's console should show the line `$line`")
    world.millsConsoleLines should contain(line)
  }
}
