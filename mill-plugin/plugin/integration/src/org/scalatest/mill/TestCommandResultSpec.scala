package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag

final class TestCommandResultSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with SharedFixtureBuilds {

  private val sharedResultBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.result, WorkspaceReset.fixtureFiles(os.sub / "core" / "test" / "src" / "samples"))(_ => ())

  private def withResultFixture[A](source: String, className: String)(test: FixtureBuild => A): A =
    withFixtureBuild(FixtureName.result) { build =>
      build.addSuiteFile(build.workspace / "suites" / source, s"$className.scala")
      test(build)
    }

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

  Feature("A registered test for which the run sends no event, and which is neither attributed nor marked ignored, fails the test command") {

    Scenario("A test ConfigMapWrapperSuite registers only under an empty config map is shown as not run, and fails the test command", AreaTag.HumanReadable) {
      val result = withResultFixture("ConfigSpec.scala", "ConfigSpec") { build =>
        Given("ConfigSpec, run through ConfigMapWrapperSuite, whose scope \"A config\" holds \"remote\" where its config map holds db, and \"local\" where it does not")
        And("the module's own ScalaTest arguments are -Ddb=on")
        build.setModuleArguments(Seq("-Ddb=on"))
        When("mill scalatest/test core.test is invoked")
        build.runTestCommand("core.test")
      }

      Then("the human-readable output shows \"remote\", then \"local\" as not run")
      withClue(result.debugString) {
        result.treeLines shouldBe Seq(
          "[core.test]",
          "  ConfigSpec:",
          "    A config",
          "      - remote",
          "      - local *** NOT RUN ***"
        )
      }

      And("the test command fails")
      shouldFailTheModulesTests(result)
    }
  }

  Feature("A worker that dies fails the test command, whether or not a run existed in it") {

    Scenario("A test calling System.exit(0) fails the test command", AreaTag.Workers) {
      Given("ExitSuite, whose test \"exits\" calls System.exit(0)")
      When("mill scalatest/test core.test is invoked")
      val result = runInSharedResultBuild("ExitSuite.scala", "ExitSuite")
      Then("the test command fails")
      shouldFailTheModulesTests(result)
    }

    Scenario("A worker JVM that exits before any run exists in it fails the test command", AreaTag.Workers) {
      val result = withResultFixture("AddSuite.scala", "AddSuite") { build =>
        Given("AddSuite, and forkArgs holding -XX:+NoSuchOption")
        build.addToTestModule("""def forkArgs = Seq("-XX:+NoSuchOption")""")
        When("mill scalatest/test core.test is invoked")
        build.runTestCommand("core.test")
      }
      Then("the test command fails")
      shouldFailTheModulesTests(result)
    }
  }

  Feature("A stop that a test requests stops its whole run") {

    Scenario("A run that a test stops is shown stopped", AreaTag.HumanReadable) {
      Given("QuitSuite, whose one test requests that the run stop")
      When("mill scalatest/test core.test is invoked")
      val result = runInSharedResultBuildWithStopperHoldingSuite(_.addSuites("QuitSuite"))

      Then("the human-readable output shows Run 1:, ending with the line that says the run stopped")
      withClue(result.debugString) {
        val runLines = result.subtreeOf("Run 1:").map(_.trim)
        runLines.headOption shouldBe Some("Run 1:")
        runLines.lastOption shouldBe Some("*** RUN STOPPED ***")
      }
    }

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

  Feature("The test command's failure lists no test") {

    Scenario("A failed test is not named outside the human-readable output", AreaTag.HumanReadable) {
      Given("StackFlatSpec, whose test \"have size 0\" fails")
      When("mill scalatest/test core.test is invoked")
      val result = runInSharedResultBuild("StackFlatSpec.scala", "StackFlatSpec")

      Then("the test command fails")
      shouldFailTheModulesTests(result)

      And("the human-readable output names \"have size 0\", and no other console line does")
      withClue(result.debugString) {
        result.treeLines.exists(_.contains("have size 0")) shouldBe true
        result.consoleLinesOutsideHumanReadableOutput.filter(_.contains("have size 0")) shouldBe empty
      }
    }
  }
}
