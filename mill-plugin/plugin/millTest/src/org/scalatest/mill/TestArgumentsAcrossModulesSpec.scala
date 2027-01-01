package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class TestArgumentsAcrossModulesSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with GherkinKeywords
    with should.Matchers
    with BuildSteps
    with SeveralModulesSteps
    with ScalatestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private val report: String = "report.json"

  private val alphaAndBeta: Seq[String] = Seq("alpha.test", "beta.test")

  private def givenTheTestArgumentsBackground(world: ScalatestCommandWorld): Unit = {
    givenABuildThatAddsThePlugin()
    andAlphaTestAndBetaTestUseThatRelease()
    andAlphaTestHoldsAlpha1AndAlpha2AndBetaTestHoldsBeta1(world, tagsOfFast = Set("samples.Fast"))
    And("each of those suites is an AnyFunSuite with two tests, fast and slow, both of which succeed, and only fast is tagged samples.Fast")
    And("each of those modules holds the object samples.Fast, which extends org.scalatest.Tag with the name samples.Fast and is not a test class")
    And("<markers> is an absolute path at which an empty folder exists, and each test, when it runs, creates the file <suite>.<test> in <markers>")
    And("scalatest/test is invoked as mill -j 2 scalatest/test alpha.test beta.test -fJ <report> <arguments>, each argument reaching mill exactly as written, with no shell expansion")
    andNothingExistsAtTheReport()
    andTheJsonOutputIsParsedFromTheReport()
  }

  private def whenInvokedOnBothModulesWith(world: ScalatestCommandWorld, arguments: String*): CommandRun =
    whenInvokedWithTheArguments(world, report, alphaAndBeta)(arguments*)

  Feature("Test arguments across modules") {

    Scenario("Suite matchers that match only alpha.test's classes") {
      ScalatestCommandWorld.within { world =>
        givenTheTestArgumentsBackground(world)
        val run = whenInvokedOnBothModulesWith(world, "--", "-w", "samples.Alpha1")
        val json = world.files.jsonRoot(report)
        val betaTest = json.moduleNode(ModuleName("beta.test"))

        Then("the files in <markers> are exactly Alpha1.fast and Alpha1.slow")
        world.timesEachTestRan.keySet shouldBe Set("Alpha1.fast", "Alpha1.slow")

        And("in the JSON output, the module node beta.test has no run node and no failures, and its outcome is noTestsMatched")
        betaTest.runs shouldBe empty
        betaTest.keysHeld("failures") shouldBe empty
        betaTest.outcome shouldBe Some("noTestsMatched")

        And("no test worker of beta.test started")
        world.build.testArgumentsOfWorkers("beta.test") shouldBe empty

        And("in the JSON output, the module node alpha.test has no failures")
        json.moduleNode(ModuleName("alpha.test")).keysHeld("failures") shouldBe empty

        theJsonOutputsRootShouldHaveNoFailures(And, json)

        scalatestTestSucceeds(And, run)
      }
    }

    Scenario("A module that the suite matchers match no test class of is left out of the human-readable output") {
      ScalatestCommandWorld.within { world =>
        givenTheTestArgumentsBackground(world)
        val run = whenInvokedOnBothModulesWith(world, "-oH", "--", "-w", "samples.Alpha1")

        Then("stdout has the line [alpha.test]")
        run.stdoutWithoutColourOrIndent should contain("[alpha.test]")

        But("stdout does not have the line [beta.test]")
        run.stdoutWithoutColourOrIndent should not contain "[beta.test]"
      }
    }

    Scenario("One of two suite matchers matches no test class of any selected module") {
      ScalatestCommandWorld.within { world =>
        givenTheTestArgumentsBackground(world)
        val run = whenInvokedOnBothModulesWith(world, "--", "-s", "samples.Alpha1", "-s", "samples.Gamma")

        Then("the files in <markers> are exactly Alpha1.fast and Alpha1.slow")
        world.timesEachTestRan.keySet shouldBe Set("Alpha1.fast", "Alpha1.slow")

        scalatestTestSucceeds(And, run)
      }
    }

    Scenario("A test matcher after the first of two suite matchers applies only to the first one's suite") {
      ScalatestCommandWorld.within { world =>
        givenTheTestArgumentsBackground(world)
        val run = whenInvokedOnBothModulesWith(world, "--", "-s", "samples.Alpha1", "-t", "fast", "-s", "samples.Alpha2")

        Then("the files in <markers> are exactly Alpha1.fast, Alpha2.fast and Alpha2.slow")
        world.timesEachTestRan.keySet shouldBe Set("Alpha1.fast", "Alpha2.fast", "Alpha2.slow")

        And("each test worker of alpha.test receives exactly the arguments --suite-test samples.Alpha1 -t fast")
        world.build.testArgumentsOfWorkers("alpha.test").distinct shouldBe Seq(Seq("--suite-test", "samples.Alpha1", "-t", "fast"))

        scalatestTestSucceeds(And, run)
      }
    }

    Scenario("Suite matchers that match no test class of any selected module") {
      ScalatestCommandWorld.within { world =>
        givenTheTestArgumentsBackground(world)
        val run = whenInvokedOnBothModulesWith(world, "-oH", "--", "-w", "samples.Gamma")

        scalatestTestFailsBecauseNoTestsMatched(Then, run, "-w samples.Gamma")

        shouldStartNoTestAndWriteNoConsolidatedOutput(world, run, report)
      }
    }

    Scenario("Output captured before the suite matchers match no test class of any selected module reaches Mill's console") {
      ScalatestCommandWorld.within { world =>
        givenTheTestArgumentsBackground(world)
        Given("compiling alpha.test writes the line [warn] unused import to stdout")
        world.build.changeTestModule("alpha.test")(_.copy(beforeCompile = () => println("[warn] unused import")))
        val run = whenInvokedOnBothModulesWith(world, "-oH", "--", "-w", "samples.Gamma")

        Then("Mill's console shows the line [warn] unused import")
        run.stdout.linesIterator.toSeq shouldBe Seq("[warn] unused import")
      }
    }

    Scenario("beta.test does not compile, under suite matchers that match no test class of alpha.test") {
      ScalatestCommandWorld.within { world =>
        givenTheTestArgumentsBackground(world)
        failsToCompile(Given, world, "beta.test")
        val run = whenInvokedOnBothModulesWith(world, "--", "-w", "samples.Gamma")

        Then("scalatest/test fails with the message The tests of beta.test failed")
        failureMessageOf(run) shouldBe "scalatest/test: The tests of beta.test failed"

        And("in the JSON output, the module node beta.test has a failure that says it does not compile")
        world.files.jsonRoot(report).moduleNode(ModuleName("beta.test")).failureMessages shouldBe Seq(compileFailureOf("beta.test"))
      }
    }

    Scenario("Test arguments that match no test of any selected module") {
      ScalatestCommandWorld.within { world =>
        givenTheTestArgumentsBackground(world)
        val run = whenInvokedOnBothModulesWith(world, "-oH", "--", "-w", "samples", "-z", "nothing-matches")

        scalatestTestFailsBecauseNoTestsMatched(Then, run, "-w samples -z nothing-matches")

        shouldStartNoTestAndWriteNoConsolidatedOutput(world, run, report)
      }
    }
  }

  private def scalatestTestFailsBecauseNoTestsMatched(keyword: String => Unit, run: CommandRun, arguments: String): Unit = {
    val message = s"scalatest/test: no tests matched $arguments in any selected module"
    keyword(s"scalatest/test fails with the message $message")
    failureMessageOf(run) shouldBe message
  }
}
