package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.ResolvingTestCommandBuild.notATestModule
import org.scalatest.mill.ResolvingTestCommandBuild.testModule
import org.scalatest.mill.SampleSuite.withFastAndSlowSucceeding

final class ModuleSelectorArgumentsSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with BuildSteps
    with TestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private val report: String = "report.json"

  private val alphaAndBetaSuites: Seq[(String, Seq[SampleSuite])] = Seq(
    "alpha.test" -> Seq(withFastAndSlowSucceeding("Alpha1"), withFastAndSlowSucceeding("Alpha2")),
    "beta.test" -> Seq(withFastAndSlowSucceeding("Beta1"))
  )

  private val alphaAndBetaMarkers: Seq[String] = Seq("Alpha1.fast", "Alpha1.slow", "Alpha2.fast", "Alpha2.slow", "Beta1.fast", "Beta1.slow")

  private def givenTheSeveralModuleSelectorsBackground(): TestCommandWorld =
    givenTheSeveralModuleSelectorsBackgroundIn(TestCommandWorld.withSuites(alphaAndBetaSuites*))

  private def givenTheSeveralModuleSelectorsBackgroundSelectingThroughModuleSelection(): TestCommandWorld =
    givenTheSeveralModuleSelectorsBackgroundIn(TestCommandWorld.selectingAmong(withOuterModules(alphaAndBetaSuites), alphaAndBetaSuites*))

  private def withOuterModules(testModules: Seq[(String, Seq[SampleSuite])]): Seq[ResolvedModule[Unit]] =
    testModules.flatMap((name, _) => Seq(notATestModule(name.stripSuffix(".test")), testModule(name)))

  private def givenTheSeveralModuleSelectorsBackgroundIn(world: TestCommandWorld): TestCommandWorld = {
    givenABuildThatAddsThePlugin()
    And("the build's JVM test modules alpha.test and beta.test each test with com.edc::scalatest at that release, and their definitions name nothing of the plugin")
    And("each of those modules has testParallelism off and testSandboxWorkingDir on, and leaves testForkGrouping, testBatchFrameworkTasks, testArgsDefault and testReportXml unset")
    And("alpha.test holds the suites Alpha1 and Alpha2, whose classes are samples.Alpha1 and samples.Alpha2, and beta.test holds the suite Beta1, whose class is samples.Beta1")
    And("each of those suites is an AnyFunSuite with two tests, fast and slow, both of which succeed")
    And("<markers> is an absolute path at which an empty folder exists, and each test, when it runs, appends one line to the file <suite>.<test> in <markers>")
    And("the test command is invoked as mill -j 2 scalatest/test <selectors> -fJ <report> unless the scenario states its own mill command line")
    andEachArgumentReachesMillAsWritten()
    And("<report> is an absolute path at which nothing exists")
    And("the JSON output is the JSON value parsed from the file at <report> once the test command has ended")
    world
  }

  private def selector(text: String, modules: String*): ModuleSelector = ModuleSelector(text, modules.map(ModuleName(_)).toVector)

  Feature("Several module selectors") {

    Scenario("Module selectors on either side of an output argument") {
      val world = givenTheSeveralModuleSelectorsBackground()
      When("mill -j 2 scalatest/test alpha.test -fJ <report> beta.test is invoked")
      val result = world.testCommand.execute("alpha.test", "-fJ", world.outputFiles.pathOf(report).toString, "beta.test")

      Then("the JSON output's root holds exactly the module nodes alpha.test and beta.test, in that order")
      world.outputFiles.jsonRoot(report).moduleNodeNames shouldBe Seq("alpha.test", "beta.test")

      And("the JSON output's root moduleSelectors holds exactly two entries, whose selector values are alpha.test and beta.test, in that order")
      world.outputFiles.jsonRoot(report).moduleSelectors.map(_.text) shouldBe Seq("alpha.test", "beta.test")

      And("the test command succeeds")
      result shouldBe Right(())
    }

    Scenario("Only an output argument") {
      val world = givenTheSeveralModuleSelectorsBackgroundSelectingThroughModuleSelection()
      When("mill -j 2 scalatest/test -fJ <report> is invoked")
      val result = world.testCommand.execute("-fJ", world.outputFiles.pathOf(report).toString)

      millReportsTheTestCommandFailed(
        Then,
        result,
        "saying that the test command was given no module selector",
        "The test command takes one or more module selectors, but was given none"
      )

      shouldStartNoTestAndWriteNoConsolidatedOutput(world, report)
    }

    Scenario("Module selectors alpha.test __.test") {
      val world = givenTheSeveralModuleSelectorsBackgroundSelectingThroughModuleSelection()
      val result = whenInvokedWithTheModuleSelectors(world, report)("alpha.test", "__.test")

      Then("the JSON output's root holds exactly the module nodes alpha.test and beta.test, in that order")
      world.outputFiles.jsonRoot(report).moduleNodeNames shouldBe Seq("alpha.test", "beta.test")

      And(s"each of the files ${EnglishList.of(alphaAndBetaMarkers)} in <markers> holds exactly one line")
      world.build.timesRun(alphaAndBetaMarkers) shouldBe alphaAndBetaMarkers.map(_ -> 1).toMap

      And("the test command succeeds")
      result shouldBe Right(())
    }

    Scenario("Two module selectors that share a test module") {
      val world = givenTheSeveralModuleSelectorsBackgroundSelectingThroughModuleSelection()
      whenInvokedWithTheModuleSelectors(world, report)("alpha.test", "__.test")
      val moduleSelectors = world.outputFiles.jsonRoot(report).moduleSelectors

      Then("the JSON output's root moduleSelectors holds exactly two entries")
      moduleSelectors should have size 2

      And("the first entry's selector is alpha.test and its modules holds exactly alpha.test")
      moduleSelectors.head shouldBe selector("alpha.test", "alpha.test")

      And("the second entry's selector is __.test and its modules holds exactly alpha.test and beta.test, in that order")
      moduleSelectors(1) shouldBe selector("__.test", "alpha.test", "beta.test")
    }

    Scenario("A module selector's test modules are ordered by name") {
      val world = givenTheSeveralModuleSelectorsBackgroundSelectingThroughModuleSelection()
      Given(
        "the build also has the JVM test modules B1.test, b10.test and b2.test, each testing with com.edc::scalatest at the release under test and holding one AnyFunSuite whose one test succeeds"
      )
      val furtherTestModules = Seq("B1", "b10", "b2").map(module => s"$module.test" -> Seq(SampleSuite(s"${module}Suite", Seq(SampleTest("succeeds")))))
      world.adding(withOuterModules(furtherTestModules), furtherTestModules*)
      whenInvokedWithTheModuleSelectors(world, report)("__.test")
      val moduleSelectors = world.outputFiles.jsonRoot(report).moduleSelectors

      Then("the JSON output's root moduleSelectors holds exactly one entry, whose selector is __.test")
      moduleSelectors.map(_.text) shouldBe Seq("__.test")

      And("that entry's modules holds exactly B1.test, alpha.test, b10.test, b2.test and beta.test, in that order")
      moduleSelectors.head.modules shouldBe Vector("B1.test", "alpha.test", "b10.test", "b2.test", "beta.test").map(ModuleName(_))
    }
  }
}
