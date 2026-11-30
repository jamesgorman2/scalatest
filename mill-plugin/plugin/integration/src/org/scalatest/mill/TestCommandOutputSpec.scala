package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Capture
import org.scalatest.mill.tags.HumanReadable

@Capture
@HumanReadable
final class TestCommandOutputSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with FixtureBuilds {

  private lazy val brokenConstructorRun: TestCommandResult =
    withFixtureBuild(FixtureName.brokenConstructor) { build =>
      build.runTestCommandWithColour("core.test")
    }

  Feature("Only a run reaches the console, and only through the human-readable output") {

    Scenario("Neither ScalaTest's end-of-run summary nor Mill's list of failed tests reaches the console") {
      Given("core.test holds BrokenCtorSpec, which aborts, and SqrtPropSpec")
      When("the test command runs core.test")
      val result = brokenConstructorRun

      Then("no line on the console holds ScalaTest's summary or Mill's list of failed tests")
      val console = result.consoleText
      withClue(result.debugString) {
        Seq("Run completed in", "Tests: succeeded", "*** 1 SUITE ABORTED ***", "tests failed:")
          .filter(console.contains) shouldBe empty
      }
    }
  }
}
