package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.TestSuite
import org.scalatest.matchers.should

trait StackSuiteFixture extends SharedFixtureBuilds with FixtureBuildSteps with CoreTestCommandStep { this: TestSuite & GivenWhenThen & should.Matchers =>

  private val failedPopsLine: String = "- pops *** FAILED ***"

  protected val reports: os.SubPath = os.sub / "reports"

  protected val sharedStackSuiteBuild: SharedFixtureBuild =
    sharedFixtureBuild(
      FixtureName.arguments,
      WorkspaceReset.noModuleFolders
        .and(WorkspaceReset.noMarkersFolder)
        .and(WorkspaceReset.nothingAt(reports))
    )(_.addSuites("StackSuite"))

  protected def givenTheBackground(): Unit = {
    givenABuildThatAddsTheMillPlugin()
    And(
      "the build's JVM test module core.test tests with com.edc::scalatest at that release and holds the suite StackSuite, " +
        "an AnyFunSuite whose test pushes succeeds and whose test pops fails"
    )
    andEachArgumentReachesMillAsWritten()
  }

  protected def fileShouldHoldTheHumanReadableOutput(file: os.SubPath, build: FixtureBuild, result: TestCommandResult): Unit =
    withClue(result.debugString) {
      val lines = build.humanReadableOutputFile(file).trimmedUncolouredLines
      lines should contain allOf ("StackSuite:", "- pushes", failedPopsLine)
      lines.lastOption.exists(_.startsWith("Suites: ")) shouldBe true
    }
}
