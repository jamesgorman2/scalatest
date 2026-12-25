package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class ModuleSelectorArgumentsSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with BuildSteps
    with SeveralModulesSteps
    with ScalatestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private val report: String = "report.json"

  private val alphaAndBetaMarkers: Seq[String] = Seq("Alpha1.fast", "Alpha1.slow", "Alpha2.fast", "Alpha2.slow", "Beta1.fast", "Beta1.slow")

  private def givenTheSeveralModuleSelectorsBackground(world: ScalatestCommandWorld): Unit = {
    givenABuildThatAddsThePlugin()
    andAlphaTestAndBetaTestUseThatRelease()
    And("each of those modules has testParallelism off and testSandboxWorkingDir on, and leaves testForkGrouping, testBatchFrameworkTasks, testArgsDefault and testReportXml unset")
    andAlphaTestHoldsAlpha1AndAlpha2AndBetaTestHoldsBeta1(world)
    And("each of those suites is an AnyFunSuite with two tests, fast and slow, both of which succeed")
    And("<markers> is an absolute path at which an empty folder exists, and each test, when it runs, appends one line to the file <suite>.<test> in <markers>")
    And("scalatest/test is invoked as mill -j 2 scalatest/test <selectors> -fJ <report> unless the scenario states its own mill command line")
    andEachArgumentReachesMillAsWritten()
    andNothingExistsAtTheReport()
    andTheJsonOutputIsParsedFromTheReport()
  }

  private def selector(text: String, modules: String*): ModuleSelector = ModuleSelector(text, modules.map(ModuleName(_)).toVector)

  Feature("Several module selectors") {

    Scenario("Module selectors on either side of an output argument") {
      ScalatestCommandWorld.within { world =>
        givenTheSeveralModuleSelectorsBackground(world)
        When("mill -j 2 scalatest/test alpha.test -fJ <report> beta.test is invoked")
        val run = world.build.scalatestTest("alpha.test", "-fJ", world.files.pathOf(report).toString, "beta.test")

        Then("the JSON output's root holds exactly the module nodes alpha.test and beta.test, in that order")
        world.files.jsonRoot(report).moduleNodeNames shouldBe Seq("alpha.test", "beta.test")

        And("the JSON output's root moduleSelectors holds exactly two entries, whose selector values are alpha.test and beta.test, in that order")
        world.files.jsonRoot(report).moduleSelectors.map(_.text) shouldBe Seq("alpha.test", "beta.test")

        scalatestTestSucceeds(And, run)
      }
    }

    Scenario("Only an output argument") {
      ScalatestCommandWorld.within { world =>
        givenTheSeveralModuleSelectorsBackground(world)
        When("mill -j 2 scalatest/test -fJ <report> is invoked")
        val run = world.scalatestTestWritingJsonOutput(report, selectors = Nil)

        millReportsScalatestTestFailed(Then, run, "saying that scalatest/test was given no module selector", "scalatest/test: one or more module selectors required")

        shouldStartNoTestAndWriteNoConsolidatedOutput(world, run, report)
      }
    }

    Scenario("Module selectors alpha.test __.test") {
      ScalatestCommandWorld.within { world =>
        givenTheSeveralModuleSelectorsBackground(world)
        val run = whenInvokedWithTheModuleSelectors(world, report)("alpha.test", "__.test")

        Then("the JSON output's root holds exactly the module nodes alpha.test and beta.test, in that order")
        world.files.jsonRoot(report).moduleNodeNames shouldBe Seq("alpha.test", "beta.test")

        And(s"each of the files ${ EnglishList.of(alphaAndBetaMarkers) } in <markers> holds exactly one line")
        world.timesEachTestRan shouldBe alphaAndBetaMarkers.map(_ -> 1).toMap

        scalatestTestSucceeds(And, run)
      }
    }

    Scenario("Two module selectors that share a test module") {
      ScalatestCommandWorld.within { world =>
        givenTheSeveralModuleSelectorsBackground(world)
        whenInvokedWithTheModuleSelectors(world, report)("alpha.test", "__.test")
        val moduleSelectors = world.files.jsonRoot(report).moduleSelectors

        Then("the JSON output's root moduleSelectors holds exactly two entries")
        moduleSelectors should have size 2

        And("the first entry's selector is alpha.test and its modules holds exactly alpha.test")
        moduleSelectors.head shouldBe selector("alpha.test", "alpha.test")

        And("the second entry's selector is __.test and its modules holds exactly alpha.test and beta.test, in that order")
        moduleSelectors(1) shouldBe selector("__.test", "alpha.test", "beta.test")
      }
    }

    Scenario("A module selector's test modules are ordered by name") {
      ScalatestCommandWorld.within { world =>
        givenTheSeveralModuleSelectorsBackground(world)
        Given(
          "the build also has the JVM test modules B1.test, b10.test and b2.test, each testing with com.edc::scalatest at the release under test and holding one AnyFunSuite whose one test succeeds"
        )
        world.addJvmTestModules(Seq("B1.test", "b10.test", "b2.test"))
        whenInvokedWithTheModuleSelectors(world, report)("__.test")
        val moduleSelectors = world.files.jsonRoot(report).moduleSelectors

        Then("the JSON output's root moduleSelectors holds exactly one entry, whose selector is __.test")
        moduleSelectors.map(_.text) shouldBe Seq("__.test")

        And("that entry's modules holds exactly B1.test, alpha.test, b10.test, b2.test and beta.test, in that order")
        moduleSelectors.head.modules shouldBe Vector("B1.test", "alpha.test", "b10.test", "b2.test", "beta.test").map(ModuleName(_))
      }
    }
  }
}
