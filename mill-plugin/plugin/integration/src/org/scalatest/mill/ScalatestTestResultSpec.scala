package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag

final class ScalatestTestResultSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ResultFixture {

  private def runInSharedResultBuild(suite: String): MillCommandResult =
    sharedResultBuild.use { build =>
      build.addSuites(suite)
      build.runScalatestTest("core.test")
    }

  private def runInSharedResultBuildWithStopperHoldingSuite(setUp: FixtureBuild => Unit): MillCommandResult =
    sharedResultBuild.use { build =>
      build.addSuites("StopperHoldingSuite")
      setUp(build)
      build.runScalatestTest("core.test")
    }

  Feature("A worker that dies fails scalatest/test") {

    Scenario("A test calling System.exit(0) fails scalatest/test", AreaTag.Workers) {
      Given("ExitSuite, whose test \"exits\" calls System.exit(0)")
      When("mill scalatest/test core.test is invoked")
      val result = runInSharedResultBuild("ExitSuite")
      Then("scalatest/test fails")
      shouldFail(result)
    }
  }

  Feature("A command whose arguments match no test fails") {

    Scenario("A -z that matches no test fails scalatest/test", AreaTag.Arguments) {
      Given("ExitSuite, whose one test is \"exits\"")
      When("mill scalatest/test core.test -- -z nothing-matches is invoked")
      val result = sharedResultBuild.use { build =>
        build.addSuites("ExitSuite")
        build.runScalatestTest("core.test", "--", "-z", "nothing-matches")
      }
      Then("scalatest/test fails with the message scalatest/test: no tests matched -z nothing-matches in any selected module")
      shouldFail(result)
      shouldWriteToTheConsole(result, "scalatest/test: no tests matched -z nothing-matches in any selected module")
    }
  }

  Feature("A stop that a test requests stops its whole run") {

    Scenario("After a test stops the run, the run's later suite does not run", AreaTag.HumanReadable) {
      Given("QuitSuite, whose one test \"quits\" requests that the run stop")
      And("CeaseSuite, whose one test \"ceases\" requests that the run stop")
      And("both suites go to one run")
      When("mill scalatest/test core.test is invoked")
      val result = runInSharedResultBuildWithStopperHoldingSuite { build =>
        build.addSuites("QuitSuite", "CeaseSuite")
        build.addToTestModule("def testParallelism = false")
      }

      Then("the human-readable output shows the test of only one of the two suites")
      withClue(result.debugString) {
        result.treeLines.map(_.trim).count(Set("- quits", "- ceases")) shouldBe 1
      }

      And("the human-readable output shows the other suite as not run, with the reason run stopped")
      withClue(result.debugString) {
        val otherSuite = if (result.treeLines.map(_.trim).contains("- quits")) "samples.CeaseSuite" else "samples.QuitSuite"
        result.treeLines.map(_.trim) should contain(s"$otherSuite *** NOT RUN *** (run stopped)")
      }
    }
  }
}
