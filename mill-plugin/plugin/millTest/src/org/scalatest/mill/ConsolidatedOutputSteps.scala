package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should

private[mill] trait ConsolidatedOutputSteps { this: GivenWhenThen & should.Matchers =>

  private val stackSuiteLines: Seq[String] = Seq("StackSuite:", "- pushes", "- pops *** FAILED ***")

  private val testsDidNotRun: String = "the tests did not run"

  protected def aFileAnEarlierEvaluationOfScalatestTestWroteExistsAt(keyword: String => Unit, world: ScalatestCommandWorld, file: String): Unit = {
    keyword(s"a file that an earlier evaluation of scalatest/test wrote exists at $file")
    world.files.add(file)
  }

  protected def aFileExistsAt(keyword: String => Unit, world: ScalatestCommandWorld, file: String): Unit = {
    keyword(s"a file exists at $file")
    world.files.add(file)
  }

  protected def stdoutShouldHoldNoConsolidatedOutput(keyword: String => Unit, run: CommandRun): Unit = {
    keyword("stdout should hold no consolidated output")
    run.stdout shouldBe empty
  }

  protected def shouldStartNoTestAndWriteNoConsolidatedOutput(world: ScalatestCommandWorld, run: CommandRun, report: String): Unit = {
    And("no file exists in <markers>")
    world.build.testsRun shouldBe empty

    And("nothing exists at <report>")
    nothingShouldExistAt(world, report)

    stdoutShouldHoldNoConsolidatedOutput(And, run)
  }

  protected def theFileShouldHoldTheHumanReadableOutput(keyword: String => Unit, world: ScalatestCommandWorld, file: String): Unit = {
    keyword(s"the file $file should hold the human-readable output")
    shouldBeStackSuitesHumanReadableOutput(world.files.linesWithoutColourOrIndent(file))
  }

  protected def theFileShouldHoldTheSameHumanReadableOutputAs(keyword: String => Unit, world: ScalatestCommandWorld, file: String, otherFile: String): Unit = {
    keyword(s"the file $file should hold the same human-readable output as the file $otherFile")
    world.files.text(file) shouldBe world.files.text(otherFile)
  }

  protected def theFileShouldHoldJsonOutputHoldingCoreTest(keyword: String => Unit, world: ScalatestCommandWorld, file: String): Unit = {
    keyword(s"the file $file should hold JSON output whose root holds the module node core.test")
    val root = world.files.jsonRoot(file)
    root.kind shouldBe "root"
    root.moduleNodeNames shouldBe Seq("core.test")
  }

  protected def theJsonOutputsRootShouldHaveNoFailures(keyword: String => Unit, json: JsonOutputRoot): Unit = {
    keyword("the JSON output's root should have no failures")
    json.keysHeld("failures") shouldBe empty
  }

  protected def theRootShouldHaveAFailureAttachedThatShows(keyword: String => Unit, json: JsonOutputRoot, text: String): Unit = {
    keyword(s"the root should have a failure attached that shows `$text`")
    atLeast(1, json.failureMessages) should include(text)
  }

  /** @param description how the step describes the failure, which shows `text` */
  protected def moduleShouldHaveAFailureAttachedThatShows(keyword: String => Unit, json: JsonOutputRoot, module: String, description: String, text: String): Unit = {
    keyword(s"`$module` should have a failure attached that shows $description")
    atLeast(1, json.moduleNode(ModuleName(module)).failureMessages) should include(text)
  }

  protected def moduleShouldHaveNoFailureAttachedThatSaysItsTestsDidNotRun(keyword: String => Unit, json: JsonOutputRoot, module: String): Unit = {
    keyword(s"`$module` should have no failure attached that says its tests did not run")
    json.moduleNode(ModuleName(module)).failureMessages.filter(_.startsWith(testsDidNotRun)) shouldBe empty
  }

  protected def theTestShouldHaveTheOutcome(keyword: String => Unit, json: JsonOutputRoot, test: String, outcome: String): Unit = {
    keyword(s"`$test` should have the outcome $outcome")
    json.testNode(test).outcome shouldBe Some(outcome)
  }

  protected def shouldHaveOneFailure(module: JsonOutputNode): Unit =
    module.failureMessages should have size 1

  private def nothingShouldExistAt(world: ScalatestCommandWorld, report: String): Unit = world.files.exists(report) shouldBe false

  private def shouldBeStackSuitesHumanReadableOutput(lines: Seq[String]): Unit = {
    lines should contain allElementsOf stackSuiteLines
    lines.lastOption.getOrElse("") should startWith("Suites: ")
  }
}
