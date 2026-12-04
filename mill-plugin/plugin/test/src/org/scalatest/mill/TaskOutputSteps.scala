package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.CapturedLine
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

  protected def nestedTaskWritesTheLine(keyword: String => Unit, world: TaskOutputWorld, taskActivity: String, module: String, verb: String, line: String): Unit = {
    keyword(s"$taskActivity `$module` $verb the line `$line`")
    world.nestedTaskOfModuleWrites(module, line)
  }

  protected def dependsOnTheModule(keyword: String => Unit, world: TaskOutputWorld, dependent: String, dependency: String): Unit = {
    keyword(s"`$dependent` depends on the module `$dependency`")
    world.addModuleDependency(dependent, dependency)
  }

  protected def bothDependOnTheModule(keyword: String => Unit, world: TaskOutputWorld, first: String, second: String, dependency: String): Unit = {
    keyword(s"`$first` and `$second` both depend on the module `$dependency`")
    world.addModuleDependency(first, dependency)
    world.addModuleDependency(second, dependency)
  }

  protected def priyaIsRunningTheTestCommandOnOnly(keyword: String => Unit, world: TaskOutputWorld, module: String): Unit = {
    keyword(s"Priya is running the test command on `$module` only")
    world.runTestCommandOn(Seq(module))
  }

  protected def millPrefixesEachLineThatCompilingWrites(keyword: String => Unit, module: String, prefix: String): Unit =
    keyword(s"Mill prefixes each line that compiling `$module` writes with `$prefix`")

  protected def whenCompilingWritesTheLine(world: TaskOutputWorld, module: String, line: String): Unit = {
    When(s"compiling `$module` writes the line `$line`")
    world.taskOfTheRunWrites(TaskOutputWorld.compileOf(module), TaskOutputWorld.taskWriteOf(Seq(line), LineStream.Stderr))
  }

  protected def whenMillsTestRunnerWritesTheLineOutsideAnyRun(world: TaskOutputWorld, module: String, line: String): Unit = {
    When(s"Mill's test runner writes the line `$line` for `$module` outside any run")
    world.taskOfTheRunWrites(TaskOutputWorld.runOf(module), TaskOutputWorld.taskWriteOf(Seq(line), LineStream.Stderr))
  }

  protected def whenCompilingFails(world: TaskOutputWorld, module: String): Unit = {
    When(s"compiling `$module` fails")
    val compile = TaskOutputWorld.compileOf(module)
    world.taskOfTheRunWrites(compile, TaskOutputWorld.taskWriteOf(Seq(s"[error] $compile task failed"), LineStream.Stderr))
  }

  protected def whenCompilingLogsTheWarningInYellow(world: TaskOutputWorld, module: String, tag: String, message: String): Unit = {
    When(s"compiling `$module` logs the warning `[$tag] $message` with `$tag` in yellow")
    val colouredWarning = s"[${ TaskOutputWorld.yellow }$tag${ TaskOutputWorld.reset }] $message"
    world.taskOfTheRunWrites(TaskOutputWorld.compileOf(module), TaskOutputWorld.taskWriteOf(Seq(colouredWarning), LineStream.Stderr))
  }

  protected def whenCompilingLogsTheseLinesInOneWrite(world: TaskOutputWorld, module: String, lines: String*): Unit = {
    When((s"compiling `$module` logs these lines in one write:" +: lines.map(line => s"  $line")).mkString("\n"))
    world.taskOfTheRunWrites(TaskOutputWorld.compileOf(module), TaskOutputWorld.taskWriteOf(lines, LineStream.Stderr))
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
    world.endTestCommandAndReadLinesCapturedAgainst(module) should contain(line)
  }

  protected def shouldNotHaveTheLineCapturedAgainstIt(keyword: String => Unit, world: TaskOutputWorld, module: String, line: String): Unit = {
    keyword(s"`$module` should not have the line `$line` captured against it")
    world.endTestCommandAndReadLinesCapturedAgainst(module) should not contain line
  }

  protected def theRootShouldHaveTheLineCapturedAgainstIt(keyword: String => Unit, world: TaskOutputWorld, line: String): Unit = {
    keyword(s"the root should have the line `$line` captured against it")
    world.endTestCommand().capturedLines.map(TaskOutputWorld.textOf) should contain(line)
  }

  protected def shouldHaveTheStderrLineCapturedAgainstIt(keyword: String => Unit, world: TaskOutputWorld, module: String, line: String): Unit = {
    keyword(s"`$module` should have the stderr line `$line` captured against it")
    stderrLinesCapturedAgainst(world, module) should contain(line)
  }

  protected def shouldHaveTheStderrLineCapturedAgainstItAfterTheLine(keyword: String => Unit, world: TaskOutputWorld, module: String, line: String, earlierLine: String): Unit = {
    keyword(s"`$module` should have the stderr line `$line` captured against it after the line `$earlierLine`")
    stderrLinesCapturedAgainst(world, module).dropWhile(_ != earlierLine).drop(1) should contain(line)
  }

  protected def millsConsoleShouldNotShowTheLine(keyword: String => Unit, world: TaskOutputWorld, line: String): Unit = {
    keyword(s"Mill's console should not show the line `$line`")
    world.console.lines should not contain line
  }

  private def stderrLinesCapturedAgainst(world: TaskOutputWorld, module: String): Seq[String] =
    world.endTestCommand().capturedLinesOf(ModuleName(module)).collect { case line: CapturedLine.Stderr => TaskOutputWorld.textOf(line) }

  protected def millsConsoleShouldShowTheLine(keyword: String => Unit, world: TaskOutputWorld, line: String): Unit = {
    keyword(s"Mill's console should show the line `$line`")
    world.console.lines should contain(line)
  }

  protected def millsConsoleShouldNotShowTheLineOutsideTheConsolidatedOutput(keyword: String => Unit, world: TaskOutputWorld, line: String): Unit = {
    keyword(s"Mill's console should not show the line `$line` outside the consolidated output")
    world.console.lines should not contain line
  }
}
