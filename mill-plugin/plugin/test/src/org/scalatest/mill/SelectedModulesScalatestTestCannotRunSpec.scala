package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.ResolvingTestCommandBuild.notATestModule
import org.scalatest.mill.ResolvingTestCommandBuild.testModule
import org.scalatest.mill.ResolvingTestCommandBuild.testModuleOffTheJvm

final class SelectedModulesScalatestTestCannotRunSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with BuildSteps
    with TestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private val report: String = "report.json"

  Feature("Modules scalatest/test cannot run") {

    Scenario("Module selectors alpha.test, util and tool") {
      val world = givenTheBuildOfAlphaTestAndOtherTestModules()
      Given("the build also has the JVM modules util and tool, neither of which is a test module or holds a module")
      world.add(Seq("util", "tool").map(notATestModule))
      val result = whenInvokedWithTheModuleSelectors(world, report)("alpha.test", "util", "tool")

      millReportsScalatestTestFailed(
        Then,
        result,
        "naming the module selectors util and tool",
        "Module selector util does not resolve to a test module",
        "Module selector tool does not resolve to a test module"
      )

      shouldStartNoTestAndWriteNoConsolidatedOutput(world, report)
    }
  }

  private def givenTheBuildOfAlphaTestAndOtherTestModules(): TestCommandWorld = {
    givenABuildThatAddsThePlugin()
    And("the build's JVM test module alpha.test tests with com.edc::scalatest at that release and holds the suite Alpha1, an AnyFunSuite whose test fast succeeds")
    And(
      "the build also has these test modules, each with one test that succeeds: " +
        "munit.test, on the JVM, testing with MUnit; " +
        "utest.test, on the JVM, testing with uTest; " +
        "upstream.test, on the JVM, testing with org.scalatest::scalatest 3.2.20; " +
        "other.test, on the JVM, testing with com.edc::scalatest at a release other than the release under test, which a repository the build uses holds; " +
        "js.test, on Scala.js, testing with com.edc::scalatest at the release under test, in NodeJs; " +
        "native.test, on Native, testing with com.edc::scalatest at the release under test"
    )
    And(
      "the build also has the JVM test module unresolved.test, which tests with com.edc::scalatest at the release under test, holds one test that succeeds, " +
        "and whose mvnDeps also holds com.example::absent:0.0.1, which no repository the build uses holds"
    )
    And("<markers> is an absolute path at which an empty folder exists, and each test, when it runs, creates a file in <markers>")
    And("<report> is an absolute path at which a file exists")
    val world = TestCommandWorld.selectingAmong(
      Seq("alpha.test", "munit.test", "utest.test", "upstream.test", "other.test", "unresolved.test").map(testModule) ++
        Seq("js.test", "native.test").map(testModuleOffTheJvm) ++
        Seq(notATestModule("alpha")),
      "alpha.test" -> Seq(SampleSuite("Alpha1", Seq(SampleTest("fast"))))
    )
    world.outputFiles.addFile(report)
    And("scalatest/test is invoked as mill -j 2 scalatest/test <selectors> -fJ <report>, each argument reaching mill exactly as written, with no shell expansion")
    world
  }
}
