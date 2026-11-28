package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.Suite
import org.scalatest.matchers.should

trait StackSuiteFixture extends SharedFixtureBuilds { this: Suite & GivenWhenThen & should.Matchers =>

  protected val sharedStackSuiteBuild: SharedFixtureBuild =
    sharedFixtureBuild(
      FixtureName.arguments,
      WorkspaceReset.noModuleFolders
        .and(WorkspaceReset.noMarkersFolder)
        .and(WorkspaceReset.nothingAt(os.sub / "tests.txt", os.sub / "other.txt", os.sub / "report.json", os.sub / "reports"))
    )(_.addSuites("StackSuite"))

  protected def givenStackSuite(): Unit = Given("core.test holds StackSuite, an AnyFunSuite whose test pushes succeeds and whose test pops fails")

  protected def whenInvokedWith(arguments: String*)(run: Seq[String] => TestCommandResult): TestCommandResult = {
    val testCommandArguments = "core.test" +: arguments
    When(s"mill scalatest/test ${testCommandArguments.mkString(" ")} is invoked")
    run(testCommandArguments)
  }

  protected def thenTheTestCommandShouldFail(result: TestCommandResult, messageDescription: String, messageTexts: String*): Unit = {
    Then(s"Mill should report that the test command failed, with a message $messageDescription")
    shouldFail(result)
    messageTexts.foreach(shouldWriteToTheConsole(result, _))
  }

  protected def andNeitherTestShouldHaveRun(build: FixtureBuild): Unit = {
    And("neither pushes nor pops should have run")
    build.anyTestWorkerStarted shouldBe false
  }

  protected def andStdoutShouldHoldNoConsolidatedOutput(result: TestCommandResult): Unit = {
    And("stdout should hold no consolidated output")
    shouldHoldNoConsolidatedOutput(result)
  }

  protected def shouldHoldNoConsolidatedOutput(result: TestCommandResult): Unit =
    withClue(result.debugString) {
      result.treeLines shouldBe empty
      result.summaryLinesAnywhereOnTheConsole shouldBe empty
    }
}
