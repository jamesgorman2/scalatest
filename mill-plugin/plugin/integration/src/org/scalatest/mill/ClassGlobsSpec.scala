package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Arguments

@Arguments
final class ClassGlobsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with SingleModuleFixture {

  private def runWithClassGlobsReadingJsonOutput(build: FixtureBuild, classGlobs: String*): (TestCommandResult, JsonNode) =
    runReadingJsonOutput(build, ("--" +: classGlobs)*)

  Feature("Class globs") {

    Scenario("The class glob samples.Fast, which matches no test class, fails the test command") {
      Given("Alpha1, Alpha2 and Beta1, each of whose tests creates a file in the markers folder as it runs")
      And("samples.Fast, a Tag object that is not a test class")
      When("the test command runs core.test, writing JSON output, with -- samples.Fast")
      withMarkingSuites { build =>
        val (result, json) = runWithClassGlobsReadingJsonOutput(build, "samples.Fast")

        Then("the module node core.test holds exactly one failure, the one Mill's testOnly fails with, naming samples.Fast")
        withClue(result.debugString) {
          moduleNode(json).failureMessages shouldBe Seq(noTestMatchedMessageNaming("samples.Fast"))
        }

        And("the JSON output's root holds no failure")
        withClue(result.debugString) {
          json.failureMessages shouldBe empty
        }

        And("no file exists in the markers folder, and no test worker started")
        withClue(result.debugString) {
          build.markers shouldBe empty
          build.anyTestWorkerStarted shouldBe false
        }

        And("the test command fails")
        shouldFail(result)
      }
    }
  }
}
