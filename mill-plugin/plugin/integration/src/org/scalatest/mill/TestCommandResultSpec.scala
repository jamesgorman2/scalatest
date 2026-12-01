package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag

final class TestCommandResultSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with SharedFixtureBuilds {

  private val sharedResultBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.result, WorkspaceReset.fixtureFiles(os.sub / "core" / "test" / "src" / "samples"))(_ => ())

  private def runInSharedResultBuild(source: String, className: String): TestCommandResult =
    sharedResultBuild.use { build =>
      build.addSuiteFile(build.workspace / "suites" / source, s"$className.scala")
      build.runTestCommand("core.test")
    }

  private def runInSharedResultBuildWithStopperHoldingSuite(setUp: FixtureBuild => Unit): TestCommandResult =
    sharedResultBuild.use { build =>
      build.addSuites("StopperHoldingSuite")
      setUp(build)
      build.runTestCommand("core.test")
    }

  private def shouldFailTheModulesTests(result: TestCommandResult): Unit = {
    shouldFail(result)
    shouldWriteToTheConsole(result, "The tests of core.test failed")
  }

  Feature("A worker that dies fails the test command, whether or not a run existed in it") {

    Scenario("A test calling System.exit(0) fails the test command", AreaTag.Workers) {
      Given("ExitSuite, whose test \"exits\" calls System.exit(0)")
      When("mill scalatest/test core.test is invoked")
      val result = runInSharedResultBuild("ExitSuite.scala", "ExitSuite")
      Then("the test command fails")
      shouldFailTheModulesTests(result)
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
    }
  }
}
