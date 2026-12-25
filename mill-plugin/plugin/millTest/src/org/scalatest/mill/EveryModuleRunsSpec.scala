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
    with ScalatestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private val report: String = "report.json"

  private val brokenTest: String = "broken.test"

  private val brokenTestSelectors: Seq[String] = Seq("alpha.test", brokenTest, "beta.test")

  private def givenTheSeveralModulesBackground(world: ScalatestCommandWorld): Unit = {
    givenABuildThatAddsThePlugin()
    andAlphaTestAndBetaTestUseThatRelease()
    andAlphaTestHoldsAlpha1AndAlpha2AndBetaTestHoldsBeta1(world)
    And("each of those suites is an AnyFunSuite with two tests, fast and slow, both of which succeed unless the scenario says otherwise")
    And("<markers> is an absolute path at which an empty folder exists, and each test, when it runs, creates the file <suite>.<test> in <markers>")
    And("each test, once it has failed, also creates the file <suite>.<test>.failed in <markers>")
    And("scalatest/test is invoked as mill -j 2 <flags> scalatest/test <selectors> -fJ <report> unless the scenario states its own mill command line")
    andEachArgumentReachesMillAsWritten()
    andNothingExistsAtTheReport()
    andTheJsonOutputIsParsedFromTheReport()
  }

  private def brokenTestShouldAbortWhileAlphaAndBetaRun(world: ScalatestCommandWorld, run: CommandRun, failureText: String): Unit = {
    val json = world.files.jsonRoot(report)

    Then("the files Alpha1.fast, Alpha1.slow, Beta1.fast and Beta1.slow exist in <markers>")
    world.timesEachTestRan.keySet should contain allOf ("Alpha1.fast", "Alpha1.slow", "Beta1.fast", "Beta1.slow")

    And("the JSON output's root holds exactly the module nodes alpha.test, beta.test and broken.test, in that order")
    json.moduleNodeNames shouldBe Seq("alpha.test", "beta.test", brokenTest)

    And(s"the module node broken.test holds no run node, and its failures holds exactly one entry, whose message contains $failureText")
    val brokenTestNode = json.moduleNode(ModuleName(brokenTest))
    brokenTestNode.runs shouldBe empty
    shouldHaveOneFailure(brokenTestNode)
    brokenTestNode.failureMessages.head should include(failureText)

    And("the module nodes alpha.test and beta.test have no failures")
    Seq("alpha.test", "beta.test").flatMap(module => json.moduleNode(ModuleName(module)).keysHeld("failures")) shouldBe empty

    theJsonOutputsRootShouldHaveNoFailures(And, json)

    scalatestTestFails(And, run)
  }

  private def failing(test: String)(suite: SampleSuite): SampleSuite =
    suite.copy(tests = suite.tests.map(sample => if (sample.name == test) sample.copy(failureMessage = Some(s"$test failed")) else sample))

  private def creatingTheReport(world: ScalatestCommandWorld, module: String, test: String)(suite: SampleSuite): SampleSuite = {
    val reportFromTheWorker = world.files.pathOf(report).relativeTo(world.moduleDirectory(module) / "sandbox").toString
    suite.copy(tests = suite.tests.map(sample => if (sample.name == test) sample.copy(writesFile = Some(reportFromTheWorker)) else sample))
  }

  Feature("Every selected module runs, whatever happens to the others") {

    Scenario("broken.test does not compile, flags --keep-going") {
      ScalatestCommandWorld.within { world =>
        givenTheSeveralModulesBackground(world)
        Given("the build also has the JVM test module broken.test, which tests with com.edc::scalatest at the release under test and whose sources do not compile")
        world.build.addTestModule(brokenTest, ScenarioTestModule(compileFailure = Some("Compilation failed")))
        val run = whenInvokedWithTheModuleSelectors(world, report, MillFlags.KeepGoing)(brokenTestSelectors*)

        brokenTestShouldAbortWhileAlphaAndBetaRun(world, run, compileFailureOf(brokenTest))
      }
    }

    Scenario("broken.test's tests cannot start: whose mvnDeps holds com.example::absent:0.0.1, which no repository the build uses holds") {
      ScalatestCommandWorld.within { world =>
        givenTheSeveralModulesBackground(world)
        Given(
          "the build also has the JVM test module broken.test, which tests with com.edc::scalatest at the release under test and whose mvnDeps holds com.example::absent:0.0.1, which no repository the build uses holds"
        )
        world.build.addTestModule(brokenTest, ScenarioTestModule(dependencies = Seq(ScenarioTestModule.scalatestOfThisRelease, unresolvedDependency)))
        val run = whenInvokedWithTheModuleSelectors(world, report, MillFlags.NoFlags)(brokenTestSelectors*)

        brokenTestShouldAbortWhileAlphaAndBetaRun(world, run, unresolvedDependency)
      }
    }

    Scenario("A test of alpha.test fails and the JSON output cannot be written") {
      ScalatestCommandWorld.within { world =>
        givenTheSeveralModulesBackground(world)
        Given("Alpha1's test slow fails")
        world.build.changeTestModule("alpha.test") { alphaTest =>
          alphaTest.copy(suites = alphaTest.suites.map(suite => if (suite.name == "Alpha1") failing("slow")(suite) else suite))
        }
        And("beta.test's test fast creates a file at <report>")
        world.build.changeTestModule("beta.test") { betaTest =>
          betaTest.copy(suites = betaTest.suites.map(creatingTheReport(world, "beta.test", "fast")))
        }
        val run = whenInvokedWithTheModuleSelectors(world, report)("alpha.test", "beta.test")

        Then("Mill reports that scalatest/test failed, with a message whose first line says that the tests of alpha.test failed, and whose only other line names <report>")
        val messageLines = failureMessageOf(run).linesIterator.toSeq
        messageLines should have size 2
        messageLines.head shouldBe "scalatest/test: The tests of alpha.test failed"
        messageLines.last should startWith(s"scalatest/test: cannot write ${ world.files.pathOf(report) }: ")

        And("the file at <report> is still the empty one that beta.test's test fast created")
        world.files.text(report) shouldBe empty

        And("stdout holds the failure of Alpha1's test slow")
        run.stdoutWithoutColourOrIndent should contain("- slow *** FAILED ***")

        And("the file Alpha1.slow exists in <markers>")
        world.timesEachTestRan.keySet should contain("Alpha1.slow")
      }
    }

    Scenario("Two of beta.test's fork groups each hold only samples.Beta1") {
      ScalatestCommandWorld.within { world =>
        givenTheSeveralModulesBackground(world)
        Given("beta.test's testForkGrouping gives two fork groups, each holding only samples.Beta1")
        world.build.changeTestModule("beta.test")(_.copy(forkGroups = Some(Seq(Seq("Beta1"), Seq("Beta1")))))
        val run = whenInvokedWithTheModuleSelectors(world, report, MillFlags.NoFlags)("alpha.test", "beta.test")
        val json = world.files.jsonRoot(report)
        val betaTest = json.moduleNode(ModuleName("beta.test"))

        Then("the files Alpha1.fast and Alpha1.slow exist in <markers>, and neither Beta1.fast nor Beta1.slow does")
        world.timesEachTestRan.keySet should contain allOf ("Alpha1.fast", "Alpha1.slow")
        world.timesEachTestRan.keySet should contain noneOf ("Beta1.fast", "Beta1.slow")

        And("the module node beta.test holds no run node, and its failures holds exactly one entry, whose message contains samples.Beta1 and does not contain beta.test")
        betaTest.runs shouldBe empty
        shouldHaveOneFailure(betaTest)
        betaTest.failureMessages.head should (include("samples.Beta1") and not include "beta.test")

        And("the module node beta.test has no startedAt or duration")
        betaTest.keysHeld("startedAt", "duration") shouldBe empty

        And("Mill started no worker in beta.test's module directory")
        world.build.testArgumentsOfWorkers("beta.test") shouldBe empty

        And("the module node alpha.test has no failures")
        json.moduleNode(ModuleName("alpha.test")).keysHeld("failures") shouldBe empty

        theJsonOutputsRootShouldHaveNoFailures(And, json)

        scalatestTestFails(And, run)
      }
    }
  }
}
