package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag

final class ScalatestTestOutputFilesSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with StackSuiteFixture {

  Feature("Output files") {

    // The code that writes output files is covered by both the Json and the HumanReadable areas.
    Scenario("A relative path whose folder does not exist is written below the build's workspace root", AreaTag.Json, AreaTag.HumanReadable) {
      sharedStackSuiteBuild.use { build =>
        givenTheBackground()
        And("the build's workspace holds no folder reports")
        val result = whenInvokedWith("-fH", "reports/tests.txt", "-fP", "reports/progress.txt", "-fPt", "reports/dots.txt")(build.runScalatestTest)

        Then("the file reports/tests.txt below the build's workspace root should hold the human-readable output")
        fileShouldHoldTheHumanReadableOutput(reports / "tests.txt", build, result)

        And("the file reports/progress.txt should have a line between the discovery message and the final counts")
        withClue(result.debugString) {
          val progress = uncolouredTextOf(reports / "progress.txt", build).linesIterator.toSeq
          progress.head shouldBe "Discovering Suites to run..."
          progress.last shouldBe "Suites: 1/1: 1 failed. Tests: 2/2: 1 succeeded, 1 failed"
          // Only a tick writes a line between these two. At least one tick runs after the test class becomes known and before
          // the tests end, because the test worker's JVM starts in between, and takes longer to start than the gap between two
          // ticks.
          progress.drop(1).dropRight(1) should not be empty
        }

        And("the file reports/dots.txt should hold .F, one character for each test")
        withClue(result.debugString) {
          uncolouredTextOf(reports / "dots.txt", build) shouldBe ".F"
        }
      }
    }
  }

  private def uncolouredTextOf(file: os.SubPath, build: FixtureBuild): String = MillCommandResult.withoutEscapes(os.read(build.workspace / file))
}
