package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class SelectedModulesScalatestTestCannotRunSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with BuildSteps
    with ScalatestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private val report: String = "report.json"

  private val alpha1: SampleSuite = SampleSuite("Alpha1", Seq(SampleTest("fast")))

  private val oneTestThatSucceeds: Seq[SampleSuite] = Seq(SampleSuite("OnlySuite", Seq(SampleTest("succeeds"))))

  Feature("Modules scalatest/test cannot run") {

    Scenario("Module selectors alpha.test, util and tool") {
      ScalatestCommandWorld.within { world =>
        givenTheBuildOfAlphaTestAndOtherTestModules(world)
        Given("the build also has the JVM modules util and tool, neither of which is a test module or holds a module")
        Seq("util", "tool").foreach(world.build.addModule)
        val run = whenInvokedWithTheModuleSelectors(world, report)("alpha.test", "util", "tool")

        millReportsScalatestTestFailed(
          Then,
          run,
          "naming the module selectors util and tool",
          "util does not resolve to a test module",
          "tool does not resolve to a test module"
        )

        shouldStartNoTestAndWriteNoConsolidatedOutput(world, run, report)
      }
    }
  }

  private def givenTheBuildOfAlphaTestAndOtherTestModules(world: ScalatestCommandWorld): Unit = {
    givenABuildThatAddsThePlugin()
    And("the build's JVM test module alpha.test tests with com.edc::scalatest at that release and holds the suite Alpha1, an AnyFunSuite whose test fast succeeds")
    world.build.addTestModule("alpha.test", ScenarioTestModule(suites = Seq(alpha1)))
    And(
      "the build also has these JVM test modules, each with one test that succeeds: " +
        "munit.test, testing with MUnit; " +
        "utest.test, testing with uTest; " +
        "upstream.test, testing with org.scalatest::scalatest 3.2.20; " +
        "other.test, testing with com.edc::scalatest at a release other than the release under test, which a repository the build uses holds"
    )
    Seq("munit.test", "utest.test", "upstream.test", "other.test").foreach { module =>
      world.build.addTestModule(module, ScenarioTestModule(suites = oneTestThatSucceeds, dependencies = Nil))
    }
    And(
      "the build also has the JVM test module unresolved.test, which tests with com.edc::scalatest at the release under test, holds one test that succeeds, " +
        s"and whose mvnDeps also holds $unresolvedDependency, which no repository the build uses holds"
    )
    world.build.addTestModule(
      "unresolved.test",
      ScenarioTestModule(suites = oneTestThatSucceeds, dependencies = Seq(ScenarioTestModule.scalatestOfThisRelease, unresolvedDependency))
    )
    And("<markers> is an absolute path at which an empty folder exists, and each test, when it runs, creates a file in <markers>")
    And("<report> is an absolute path at which a file exists")
    world.files.add(report)
    And("scalatest/test is invoked as mill -j 2 scalatest/test <selectors> -fJ <report>, each argument reaching mill exactly as written, with no shell expansion")
  }
}
