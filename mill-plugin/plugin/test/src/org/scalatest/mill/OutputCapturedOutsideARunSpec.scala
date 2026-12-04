package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutputCapturedOutsideARunSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private def givenTheBackground(): TaskOutputWorld = {
    val world = new TaskOutputWorld
    theBuildHasTheJvmTestModules(Given, world, "app.test", "lib.test")
    world
  }

  private def theBuildHasTheJvmTestModules(keyword: String => Unit, world: TaskOutputWorld, modules: String*): Unit = {
    keyword(s"the build has the JVM test modules ${ modules.map(module => s"`$module`").mkString(" and ") }")
    world.addModules(modules*)
  }

  private def priyaIsRunningTheTestCommandOn(keyword: String => Unit, world: TaskOutputWorld, module: String): Unit = {
    keyword(s"Priya is running the test command on `$module`")
    world.runTestCommandOn(module)
  }

  private def theConsolidationIsOpen(keyword: String => Unit, world: TaskOutputWorld, module: String): Unit = {
    keyword(s"the consolidation of Priya's test command on `$module` is open")
    world.runTestCommandOn(module)
    world.startConsolidation()
  }

  private def theConsolidationHasEnded(keyword: String => Unit, world: TaskOutputWorld, module: String): Unit = {
    keyword(s"the consolidation of Priya's test command on `$module` has ended")
    world.runTestCommandOn(module)
    world.startConsolidation()
    world.endConsolidation()
  }

  private def checkingWritesTheLine(keyword: String => Unit, world: TaskOutputWorld, module: String, line: String, tense: String): Unit = {
    keyword(s"checking `$module` $tense the line `$line`")
    world.nestedTaskWrites(OutputNode.Module(ModuleName(module)), line)
  }

  private def whenCompilingWritesTheLine(world: TaskOutputWorld, module: String, line: String): Unit = {
    When(s"compiling `$module` writes the line `$line`")
    world.nestedTaskWrites(OutputNode.Module(ModuleName(module)), line, LineStream.Stderr)
  }

  private def whenTheTestCommandStopsBeforeTheConsolidationStarts(world: TaskOutputWorld): Unit = {
    When("the test command stops before the consolidation starts")
    world.stopBeforeTheConsolidationStarts()
  }

  private def whenTheTestCommandWritesTheLine(world: TaskOutputWorld, line: String): Unit = {
    When(s"the test command writes the line `$line`")
    world.testCommandWrites(line)
  }

  private def shouldHaveTheLineCapturedAgainstIt(keyword: String => Unit, world: TaskOutputWorld, module: String, line: String): Unit = {
    keyword(s"`$module` should have the line `$line` captured against it")
    world.linesCapturedAgainst(module).map(TaskOutputWorld.textOf) should contain(line)
  }

  private def millsConsoleShouldShowTheLine(keyword: String => Unit, world: TaskOutputWorld, line: String): Unit = {
    keyword(s"Mill's console should show the line `$line`")
    world.console.lines should contain(line)
  }

  private def millsConsoleShouldNotShowTheLineOutsideTheConsolidatedOutput(keyword: String => Unit, world: TaskOutputWorld, line: String): Unit = {
    keyword(s"Mill's console should not show the line `$line` outside the consolidated output")
    world.console.lines should not contain line
  }

  Feature("Output captured outside a run") {
    info("Mill runs the selected test modules' tests in an evaluation nested inside the test command. Before that evaluation, the test command checks each selected JVM test module in another nested evaluation, the check.")
    info("The output that a task of either evaluation, or the test command's own task, writes outside any run is captured against the most specific node it can be tied to.")

    info("Rule: Output that the check writes before the consolidation starts is captured once the consolidation starts")
    info("The test command holds the check's output until the consolidation starts, then captures each line against the node that any other output of the same task is captured against.")
    info("Where the test command stops before the consolidation starts, the test command writes the check's output to Mill's console.")

    Scenario("Output of the check of a selected test module is captured against that module") {
      val world = givenTheBackground()
      priyaIsRunningTheTestCommandOn(Given, world, "app.test")

      checkingWritesTheLine(When, world, "app.test", "resolving app.test", "writes")

      shouldHaveTheLineCapturedAgainstIt(Then, world, "app.test", "resolving app.test")
    }

    Scenario("Output of the check reaches Mill's console where the test command stops before the consolidation starts") {
      val world = givenTheBackground()
      priyaIsRunningTheTestCommandOn(Given, world, "app.test")
      checkingWritesTheLine(And, world, "app.test", "resolving app.test", "wrote")

      whenTheTestCommandStopsBeforeTheConsolidationStarts(world)

      millsConsoleShouldShowTheLine(Then, world, "resolving app.test")
    }

    info("Rule: Captured output is withheld from Mill's console")
    info("The consolidation starts once the test command has checked each selected JVM test module, before any test starts.")
    info("The consolidation ends once every run has ended, before the test command writes the consolidated output.")
    info("Output that the test command's own task writes before the consolidation starts is not captured, and reaches Mill's console.")
    info("Output written after the consolidation ends is not captured, and reaches Mill's console.")

    Scenario("A compile warning written while the consolidation is open is withheld from Mill's console") {
      val world = givenTheBackground()
      theConsolidationIsOpen(Given, world, "app.test")

      whenCompilingWritesTheLine(world, "app.test", "[warn] unused import")

      millsConsoleShouldNotShowTheLineOutsideTheConsolidatedOutput(Then, world, "[warn] unused import")
    }

    Scenario("Output written after the consolidation ends reaches Mill's console") {
      val world = givenTheBackground()
      theConsolidationHasEnded(Given, world, "app.test")

      whenTheTestCommandWritesTheLine(world, "closing 2 test workers")

      millsConsoleShouldShowTheLine(Then, world, "closing 2 test workers")
    }
  }
}
