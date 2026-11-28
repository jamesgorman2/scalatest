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
        .and(
          WorkspaceReset.nothingAt(os.sub / "tests.txt", os.sub / "other.txt", os.sub / "report.json", os.sub / "other.json", os.sub / "reports")
        )
    )(_.addSuites("StackSuite"))

  private val escapeSequence = "\u001b\\[[0-9;]*[A-Za-z]".r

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

  protected def thenTheFileShouldHoldTheHumanReadableOutput(build: FixtureBuild, file: os.SubPath, result: TestCommandResult): Unit = {
    Then(s"the file $file should hold the human-readable output")
    fileShouldHoldTheHumanReadableOutput(build, file, result)
  }

  protected def andTheFileShouldHoldTheHumanReadableOutput(build: FixtureBuild, file: os.SubPath, result: TestCommandResult): Unit = {
    And(s"the file $file should hold the human-readable output")
    fileShouldHoldTheHumanReadableOutput(build, file, result)
  }

  private def fileShouldHoldTheHumanReadableOutput(build: FixtureBuild, file: os.SubPath, result: TestCommandResult): Unit =
    withClue(result.debugString) {
      val lines = os.read.lines(build.workspace / file).map(line => escapeSequence.replaceAllIn(line, "").trim)
      lines should contain allOf ("StackSuite:", "- pushes", "- pops *** FAILED ***")
      lines.lastOption.exists(_.startsWith("Suites: ")) shouldBe true
    }

  protected def thenTheFileShouldHoldJsonOutputHoldingCoreTest(build: FixtureBuild, file: os.SubPath, result: TestCommandResult): Unit = {
    Then(s"the file $file should hold JSON output whose root holds the module node core.test")
    fileShouldHoldJsonOutputHoldingCoreTest(build, file, result)
  }

  protected def andTheFileShouldHoldJsonOutputHoldingCoreTest(build: FixtureBuild, file: os.SubPath, result: TestCommandResult): Unit = {
    And(s"the file $file should hold JSON output whose root holds the module node core.test")
    fileShouldHoldJsonOutputHoldingCoreTest(build, file, result)
  }

  private def fileShouldHoldJsonOutputHoldingCoreTest(build: FixtureBuild, file: os.SubPath, result: TestCommandResult): Unit =
    withClue(result.debugString) {
      val json = JsonNode.read(build.workspace / file)
      json.kind shouldBe NodeKind.Root
      json.contentNames shouldBe Seq("core.test")
    }
}
