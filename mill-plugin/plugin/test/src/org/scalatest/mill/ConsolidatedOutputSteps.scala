package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should

private[mill] trait ConsolidatedOutputSteps { this: GivenWhenThen & should.Matchers =>

  private val stackSuiteLines: Seq[String] = Seq("StackSuite:", "- pushes", "- pops *** FAILED ***")

  protected def andNothingExistsAtTheReport(): Unit =
    And("<report> is an absolute path at which nothing exists")

  protected def andTheJsonOutputIsParsedFromTheReport(): Unit =
    And("the JSON output is the JSON value parsed from the file at <report> once scalatest/test has ended")

  protected def aFileAnEarlierEvaluationOfScalatestTestWroteExistsAt(keyword: String => Unit, world: TestCommandWorld, file: String): Unit = {
    keyword(s"a file that an earlier evaluation of scalatest/test wrote exists at $file")
    world.outputFiles.addFile(file)
  }

  protected def aFileExistsAt(keyword: String => Unit, world: TestCommandWorld, file: String): Unit = {
    keyword(s"a file exists at $file")
    world.outputFiles.addFile(file)
  }

  protected def stdoutShouldHoldNoConsolidatedOutput(keyword: String => Unit, world: TestCommandWorld): Unit = {
    keyword("stdout should hold no consolidated output")
    stdoutShouldBeEmpty(world)
  }

  protected def scalatestTestShouldWriteNoConsolidatedOutput(keyword: String => Unit, world: TestCommandWorld, report: String): Unit = {
    keyword("scalatest/test should write no consolidated output")
    nothingShouldExistAt(world, report)
    stdoutShouldBeEmpty(world)
  }

  protected def shouldStartNoTestAndWriteNoConsolidatedOutput(world: TestCommandWorld, report: String): Unit = {
    And("no file exists in <markers>")
    world.build.testsRun.names shouldBe empty

    And("nothing exists at <report>")
    nothingShouldExistAt(world, report)

    stdoutShouldHoldNoConsolidatedOutput(And, world)
  }

  protected def stdoutShouldHoldTheHumanReadableOutput(keyword: String => Unit, world: TestCommandWorld): Unit = {
    keyword("stdout should hold the human-readable output")
    shouldBeStackSuitesHumanReadableOutput(world.testCommand.stdoutWithoutColourOrIndent)
  }

  protected def theFileShouldHoldTheHumanReadableOutput(keyword: String => Unit, world: TestCommandWorld, file: String): Unit = {
    keyword(s"the file $file should hold the human-readable output")
    shouldBeStackSuitesHumanReadableOutput(world.outputFiles.linesWithoutColourOrIndent(file))
  }

  protected def theFileShouldHoldTheSameHumanReadableOutputAs(keyword: String => Unit, world: TestCommandWorld, file: String, otherFile: String): Unit = {
    keyword(s"the file $file should hold the same human-readable output as the file $otherFile")
    world.outputFiles.text(file) shouldBe world.outputFiles.text(otherFile)
  }

  protected def theFileShouldHoldTheSameJsonOutputAs(keyword: String => Unit, world: TestCommandWorld, file: String, otherFile: String): Unit = {
    keyword(s"the file $file should hold the same JSON output as the file $otherFile")
    world.outputFiles.text(file) shouldBe world.outputFiles.text(otherFile)
  }

  protected def theFileShouldHoldJsonOutputHoldingCoreTest(keyword: String => Unit, world: TestCommandWorld, file: String): Unit = {
    keyword(s"the file $file should hold JSON output whose root holds the module node core.test")
    val root = world.outputFiles.jsonRoot(file)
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

  protected def theRootShouldHaveAFailureAttachedThatNames(keyword: String => Unit, json: JsonOutputRoot, module: String): Unit = {
    keyword(s"the root should have a failure attached that names `$module`")
    atLeast(1, json.failureMessages) should include(module)
  }

  /** @param description how the step describes the failure, which shows `text` */
  protected def moduleShouldHaveAFailureAttachedThatShows(keyword: String => Unit, json: JsonOutputRoot, module: String, description: String, text: String): Unit = {
    keyword(s"`$module` should have a failure attached that shows $description")
    atLeast(1, json.moduleNode(ModuleName(module)).failureMessages) should include(text)
  }

  protected def moduleShouldHaveAFailureAttachedThatSaysItsTestsDidNotRun(keyword: String => Unit, json: JsonOutputRoot, module: String): Unit = {
    keyword(s"`$module` should have a failure attached that says its tests did not run")
    json.moduleNode(ModuleName(module)).failureMessages should contain(TestCommandRun.testsDidNotRunFailure)
  }

  protected def moduleShouldHaveNoFailureAttachedThatSaysItsTestsDidNotRun(keyword: String => Unit, json: JsonOutputRoot, module: String): Unit = {
    keyword(s"`$module` should have no failure attached that says its tests did not run")
    json.moduleNode(ModuleName(module)).failureMessages should not contain TestCommandRun.testsDidNotRunFailure
  }

  protected def theTestShouldHaveTheOutcome(keyword: String => Unit, json: JsonOutputRoot, test: String, outcome: String): Unit = {
    keyword(s"`$test` should have the outcome $outcome")
    json.testNode(test).outcome shouldBe Some(outcome)
  }

  protected def theRootsEndTimeShouldBeNoEarlierThanTheEndTimeOf(keyword: String => Unit, json: JsonOutputRoot, test: String): Unit = {
    keyword(s"the root's end time should be no earlier than the end time of `$test`")
    json.endedAt should be >= json.testNode(test).endedAt
  }

  protected def moduleShouldHaveNoRun(keyword: String => Unit, json: JsonOutputRoot, module: String): Unit = {
    keyword(s"`$module` should have no run")
    json.runsOf(ModuleName(module)) shouldBe empty
  }

  protected def shouldHaveOneFailure(module: JsonOutputNode): Unit =
    module.failureMessages should have size 1

  private def stdoutShouldBeEmpty(world: TestCommandWorld): Unit = world.testCommand.stdout shouldBe empty

  private def nothingShouldExistAt(world: TestCommandWorld, report: String): Unit = world.outputFiles.exists(report) shouldBe false

  private def shouldBeStackSuitesHumanReadableOutput(lines: Seq[String]): Unit = {
    lines should contain allElementsOf stackSuiteLines
    lines.lastOption.getOrElse("") should startWith("Suites: ")
  }
}
