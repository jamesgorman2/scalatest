package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class EveryModuleRunsSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with BuildSteps
    with SeveralModulesSteps
    with TestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private def givenTheSeveralModulesBackground(): TestCommandWorld = {
    givenTheSeveralModulesBackgroundSteps()
    TestCommandWorld.withSuites(SampleSuite.ofAlphaTestAndBetaTest*)
  }

  private def givenTheSeveralModulesBackgroundSteps(): Unit = {
    givenABuildThatAddsThePlugin()
    andAlphaTestAndBetaTestUseThatRelease()
    andAlphaTestHoldsAlpha1AndAlpha2AndBetaTestHoldsBeta1()
    And("each of those suites is an AnyFunSuite with two tests, fast and slow, both of which succeed unless the scenario says otherwise")
    And("<markers> is an absolute path at which an empty folder exists, and each test, when it runs, creates the file <suite>.<test> in <markers>")
    And("each test, once it has failed, also creates the file <suite>.<test>.failed in <markers>")
    And("the test command is invoked as mill -j 2 <flags> scalatest/test <selectors> -fJ <report> unless the scenario states its own mill command line")
    andEachArgumentReachesMillAsWritten()
    andNothingExistsAtTheReport()
    andTheJsonOutputIsParsedFromTheReport()
  }

  private val report: String = "report.json"

  private val brokenTest: String = "broken.test"

  private val brokenTestSelectors: Seq[String] = Seq("alpha.test", brokenTest, "beta.test")

  private def keysOf(holds: String => Boolean, keys: String*): Seq[String] = keys.filter(holds)

  private def brokenTestShouldAbortWhileAlphaAndBetaRun(world: TestCommandWorld, result: Either[TestCommandFailure, Unit], failureText: String): Unit = {
    val json = world.outputFiles.jsonRoot(report)

    Then("the files Alpha1.fast, Alpha1.slow, Beta1.fast and Beta1.slow exist in <markers>")
    world.build.suiteTestsRun should contain allOf ("Alpha1.fast", "Alpha1.slow", "Beta1.fast", "Beta1.slow")

    And("the JSON output's root holds exactly the module nodes alpha.test, beta.test and broken.test, in that order")
    json.moduleNodeNames shouldBe Seq("alpha.test", "beta.test", brokenTest)

    And(s"the module node broken.test holds no run node, its outcome is aborted, and its failures holds exactly one entry, whose message contains $failureText")
    val brokenTestNode = json.moduleNode(ModuleName(brokenTest))
    brokenTestNode.contents.filter(_.kind == "run") shouldBe empty
    brokenTestNode.outcome shouldBe Some("aborted")
    brokenTestNode.failureMessages should have size 1
    brokenTestNode.failureMessages.head should include(failureText)

    And("the module nodes alpha.test and beta.test have no outcome and no failures")
    Seq("alpha.test", "beta.test").flatMap(module => keysOf(json.moduleNode(ModuleName(module)).holds, "outcome", "failures")) shouldBe empty

    And("the JSON output's root has no outcome and no failures")
    keysOf(json.holds, "outcome", "failures") shouldBe empty

    And("the test command fails")
    result.isLeft shouldBe true
  }

  Feature("Every selected module runs, whatever happens to the others") {

    Scenario("broken.test does not compile, flags --keep-going") {
      val world = givenTheSeveralModulesBackground()
      Given("the build also has the JVM test module broken.test, which tests with com.edc::scalatest at the release under test and whose sources do not compile")
      world.changeBuild(_.withModuleFailingItsRun(brokenTest, UpstreamTaskFailure.of(TaskName("broken.test.compile"), "Compilation failed")))
      val result = whenInvokedWithTheModuleSelectors(world, report, Some("the flags --keep-going"))(brokenTestSelectors*)

      brokenTestShouldAbortWhileAlphaAndBetaRun(world, result, "broken.test.compile Compilation failed")
    }

    Scenario("broken.test's tests cannot start: whose mvnDeps holds com.example::absent:0.0.1, which no repository the build uses holds") {
      val world = givenTheSeveralModulesBackground()
      Given(
        "the build also has the JVM test module broken.test, which tests with com.edc::scalatest at the release under test and whose mvnDeps holds com.example::absent:0.0.1, which no repository the build uses holds"
      )
      world.changeBuild(
        _.withModuleFailingItsCheck(
          brokenTest,
          "Resolution failed for 1 modules:\n--------------------------------------------\n  com.example:absent_3:0.0.1 \n\tnot found"
        )
      )
      val result = whenInvokedWithTheModuleSelectors(world, report, Some("no flags"))(brokenTestSelectors*)

      brokenTestShouldAbortWhileAlphaAndBetaRun(world, result, "com.example:absent_3:0.0.1")
    }

    Scenario("A test of alpha.test fails and the JSON output cannot be written") {
      val world = givenTheSeveralModulesBackground()
      Given("Alpha1's test slow fails")
      world.changeBuild(_.withTestFailing("Alpha1", "slow"))
      And("a regular file exists at <blocker>")
      world.outputFiles.addFile("blocker")
      val reportInsideBlocker = world.outputFiles.pathOf(s"blocker/$report").toString
      When("mill -j 2 scalatest/test alpha.test beta.test -fJ <blocker>/report.json is invoked")
      val result = world.testCommand.execute("alpha.test", "beta.test", "-fJ", reportInsideBlocker)

      millReportsTheTestCommandFailed(Then, result, "naming <blocker>/report.json", reportInsideBlocker)

      And("that message names neither alpha.test nor beta.test")
      failureMessageOf(result) should (not include "alpha.test" and not include "beta.test")
    }

    Scenario("Two of beta.test's fork groups each hold only samples.Beta1") {
      givenTheSeveralModulesBackgroundSteps()
      Given("beta.test's testForkGrouping gives two fork groups, each holding only samples.Beta1")
      val build = new AlphaAndBetaTestModules(forkGroupsOfBetaTest = 2)
      val result = whenInvokedWithTheModuleSelectors(build.testCommand, build.outputFiles, report, Some("no flags"))("alpha.test", "beta.test")
      val json = build.outputFiles.jsonRoot(report)
      val betaTest = json.moduleNode(ModuleName("beta.test"))

      Then("the files Alpha1.fast and Alpha1.slow exist in <markers>, and neither Beta1.fast nor Beta1.slow does")
      build.markers should contain allOf ("Alpha1.fast", "Alpha1.slow")
      build.markers should contain noneOf ("Beta1.fast", "Beta1.slow")

      And("the module node beta.test holds no run node, its outcome is aborted, and its failures holds exactly one entry, whose message contains samples.Beta1 and does not contain beta.test")
      betaTest.runs shouldBe empty
      betaTest.outcome shouldBe Some("aborted")
      betaTest.failureMessages should have size 1
      betaTest.failureMessages.head should (include("samples.Beta1") and not include "beta.test")

      And("the module node beta.test has no startedAt, endedAt or duration")
      keysOf(betaTest.holds, "startedAt", "endedAt", "duration") shouldBe empty

      And("Mill started no worker in beta.test's module folder")
      build.launcherOf("beta.test").launches shouldBe empty

      And("the module node alpha.test has no outcome and no failures")
      keysOf(json.moduleNode(ModuleName("alpha.test")).holds, "outcome", "failures") shouldBe empty

      And("the JSON output's root has no outcome and no failures")
      keysOf(json.holds, "outcome", "failures") shouldBe empty

      And("the test command fails")
      result.isLeft shouldBe true
    }
  }
}
