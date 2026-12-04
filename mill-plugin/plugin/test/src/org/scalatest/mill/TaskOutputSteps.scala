package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should

private[mill] trait TaskOutputSteps { this: GivenWhenThen & should.Matchers =>

  protected def theConsolidationIsOpen(keyword: String => Unit, world: TaskOutputWorld, module: String): Unit = {
    keyword(s"the consolidation of Priya's test command on `$module` is open")
    world.openConsolidationOn(module)
  }

  protected def theConsolidationHasEnded(keyword: String => Unit, world: TaskOutputWorld, module: String): Unit = {
    keyword(s"the consolidation of Priya's test command on `$module` has ended")
    world.endConsolidationOn(module)
  }

  /** @param task how the step names the nested task, such as `checking` */
  protected def nestedTaskWritesTheLine(keyword: String => Unit, world: TaskOutputWorld, task: String, module: String, verb: String, line: String): Unit = {
    keyword(s"$task `$module` $verb the line `$line`")
    world.nestedTaskWrites(OutputNode.Module(ModuleName(module)), line)
  }

  protected def whenTheTestCommandStopsBeforeTheConsolidationStarts(world: TaskOutputWorld): Unit = {
    When("the test command stops before the consolidation starts")
    world.stopBeforeTheConsolidationStarts()
  }

  protected def whenTheTestCommandWritesTheLine(world: TaskOutputWorld, line: String): Unit = {
    When(s"the test command writes the line `$line`")
    world.testCommandWrites(line)
  }

  protected def shouldHaveTheLineCapturedAgainstIt(keyword: String => Unit, world: TaskOutputWorld, module: String, line: String): Unit = {
    keyword(s"`$module` should have the line `$line` captured against it")
    world.endTestCommand().capturedLinesOf(ModuleName(module)).map(TaskOutputWorld.textOf) should contain(line)
  }

  protected def millsConsoleShouldShowTheLine(keyword: String => Unit, world: TaskOutputWorld, line: String): Unit = {
    keyword(s"Mill's console should show the line `$line`")
    world.console.lines should contain(line)
  }

  protected def millsConsoleShouldNotShowTheLineOutsideTheConsolidatedOutput(keyword: String => Unit, world: TaskOutputWorld, line: String): Unit = {
    keyword(s"Mill's console should not show the line `$line` outside the consolidated output")
    world.console.lines should not contain line
  }
}
