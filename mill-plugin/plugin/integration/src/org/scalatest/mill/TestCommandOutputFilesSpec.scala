package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Arguments

@Arguments
final class TestCommandOutputFilesSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with StackSuiteFixture {

  Feature("Output files") {

    Scenario("An -fH as the last argument fails the test command before any test starts") {
      sharedStackSuiteBuild.use { build =>
        givenStackSuite()
        val result = whenInvokedWith("-fH")(build.runTestCommand)

        thenTheTestCommandShouldFail(result, "saying that -fH takes a path", "-fH takes a path")
        andNeitherTestShouldHaveRun(build)
        andStdoutShouldHoldNoConsolidatedOutput(result)
      }
    }

    val charactersOnAnFj = Seq("c", "w", "d")

    for (character <- charactersOnAnFj) {
      Scenario(s"An -fJ with the character $character writes the JSON output") {
        sharedStackSuiteBuild.use { build =>
          givenStackSuite()
          val result = whenInvokedWith(s"-fJ$character", "report.json")(build.runTestCommand)

          Then("the file report.json should hold JSON output whose root holds the module node core.test")
          withClue(result.debugString) {
            val json = build.jsonOutput
            json.kind shouldBe NodeKind.Root
            json.contentNames shouldBe Seq("core.test")
          }
        }
      }
    }
  }
}
