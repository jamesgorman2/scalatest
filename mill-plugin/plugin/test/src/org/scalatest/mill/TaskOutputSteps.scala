package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should

private[mill] trait TaskOutputSteps extends ConsolidationSteps with CompilingSteps with MillsConsoleSteps with CapturedOutputSteps { this: GivenWhenThen & should.Matchers =>

  protected def theConsolidationHasEnded(keyword: String => Unit, world: TaskOutputWorld, module: String): Unit = {
    keyword(s"the consolidation of Priya's evaluation of `scalatest/test` on `$module` has ended")
    world.endConsolidationOn(module)
  }

  protected def dependsOnTheModule(keyword: String => Unit, world: TaskOutputWorld, dependent: String, dependency: String): Unit = {
    keyword(s"`$dependent` depends on the module `$dependency`")
    world.addModuleDependency(Seq(dependent), dependency)
  }

  protected def bothDependOnTheModule(keyword: String => Unit, world: TaskOutputWorld, first: String, second: String, dependency: String): Unit = {
    keyword(s"`$first` and `$second` both depend on the module `$dependency`")
    world.addModuleDependency(Seq(first, second), dependency)
  }

  protected def priyaIsRunningScalatestTestOnOnly(keyword: String => Unit, world: TaskOutputWorld, module: String): Unit = {
    keyword(s"Priya is running `scalatest/test` on `$module` only")
    world.startScalatestTestOn(Seq(module))
  }

  protected def millPrefixesEachLineThatCompilingWrites(keyword: String => Unit, world: TaskOutputWorld, module: String, prefix: String): Unit = {
    keyword(s"Mill prefixes each line that compiling `$module` writes with `$prefix`")
    world.millPrefixesEachLineThatCompilingWrites(module, prefix)
  }

  protected def whenMillsTestRunnerWritesTheLineOutsideAnyRun(world: TaskOutputWorld, module: String, line: String): Unit = {
    When(s"Mill's test runner writes the line `$line` for `$module` outside any run")
    world.millsTestRunnerWritesOutsideAnyRun(module, line)
  }

  protected def whenCompilingFails(world: TaskOutputWorld, module: String): Unit = {
    When(s"compiling `$module` fails")
    world.compilingFails(module)
  }

  protected def whenCompilingLogsTheWarningInYellow(world: TaskOutputWorld, module: String, tag: String, message: String): Unit = {
    When(s"compiling `$module` logs the warning `[$tag] $message` with `$tag` in yellow")
    world.compilingLogsTheWarningInYellow(module, tag, message)
  }

  protected def whenScalatestTestsOwnTaskWritesTheLine(world: TaskOutputWorld, line: String): Unit = {
    When(s"`scalatest/test`'s own task writes the line `$line`")
    world.scalatestTestWrites(line)
  }

  protected def theRootShouldHaveTheLineCapturedAgainstIt(keyword: String => Unit, world: TaskOutputWorld, line: String): Unit = {
    keyword(s"the root should have the line `$line` captured against it")
    world.endScalatestTestAndReadLinesCapturedAgainstTheRoot() should contain(line)
  }

  protected def shouldHaveTheStderrLineCapturedAgainstIt(keyword: String => Unit, world: TaskOutputWorld, module: String, line: String): Unit = {
    keyword(s"`$module` should have the stderr line `$line` captured against it")
    world.endScalatestTestAndReadStderrLinesCapturedAgainst(module) should contain(line)
  }

  protected def shouldHaveTheStderrLineCapturedAgainstItAfterTheLine(keyword: String => Unit, world: TaskOutputWorld, module: String, line: String, earlierLine: String): Unit = {
    keyword(s"`$module` should have the stderr line `$line` captured against it after the line `$earlierLine`")
    world.endScalatestTestAndReadStderrLinesCapturedAgainst(module) should contain inOrder (earlierLine, line)
  }
}
