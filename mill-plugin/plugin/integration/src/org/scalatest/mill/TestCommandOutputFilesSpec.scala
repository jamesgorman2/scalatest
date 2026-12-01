package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag

final class TestCommandOutputFilesSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with StackSuiteFixture {

  private def theWorkspaceHoldsNoFolderReports(keyword: String => Unit, build: FixtureBuild): Unit = {
    keyword("the build's workspace holds no folder reports")
    build.workspaceEntries.removeAnythingAt(reports)
  }

  Feature("Output files") {

    // The code that writes output files is covered by both the Json and the HumanReadable areas.
    Scenario("A relative path whose folder does not exist is written below the build's workspace root", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        theWorkspaceHoldsNoFolderReports(And, build)
        val result = whenInvokedWith("-fH", "reports/tests.txt")(build.runTestCommand)

        Then("the file reports/tests.txt below the build's workspace root should hold the human-readable output")
        fileShouldHoldTheHumanReadableOutput(reports / "tests.txt", build, result)
      }
    }
  }
}
