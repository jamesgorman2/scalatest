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
    with TestCommandInvocationSteps {

  private def givenTheSeveralModulesBackground(): TestCommandWorld = {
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
    TestCommandWorld.withSuites(SampleSuite.ofAlphaTestAndBetaTest*)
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

    final case class CauseOfTestsNotStarting(cause: String, broken: StubTestCommandBuild => StubTestCommandBuild, failureText: String)

    val causesOfTestsNotStarting = Seq(
      CauseOfTestsNotStarting(
        cause = "whose mvnDeps holds com.example::absent:0.0.1, which no repository the build uses holds",
        broken = _.withModuleFailingItsCheck(
          brokenTest,
          "Resolution failed for 1 modules:\n--------------------------------------------\n  com.example:absent_3:0.0.1 \n\tnot found"
        ),
        failureText = "com.example:absent_3:0.0.1"
      ),
      CauseOfTestsNotStarting(
        cause = "whose generatedSources task throws an exception whose message is generatedSources throws as the scenario asks",
        broken = _.withModuleFailingItsRun(
          brokenTest,
          UpstreamTaskFailure.of(TaskName("broken.test.generatedSources"), "generatedSources throws as the scenario asks")
        ),
        failureText = "broken.test.generatedSources generatedSources throws as the scenario asks"
      )
    )

    for (notStarting <- causesOfTestsNotStarting) {
      Scenario(s"broken.test's tests cannot start: ${notStarting.cause}") {
        val world = givenTheSeveralModulesBackground()
        Given(s"the build also has the JVM test module broken.test, which tests with com.edc::scalatest at the release under test and ${notStarting.cause}")
        world.changeBuild(notStarting.broken)
        val result = whenInvokedWithTheModuleSelectors(world, report, Some("no flags"))(brokenTestSelectors*)

        brokenTestShouldAbortWhileAlphaAndBetaRun(world, result, notStarting.failureText)
      }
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
  }
}
