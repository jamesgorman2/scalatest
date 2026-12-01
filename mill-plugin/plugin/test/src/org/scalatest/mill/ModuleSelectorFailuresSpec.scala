package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.ResolvingTestCommandBuild.notATestModule
import org.scalatest.mill.ResolvingTestCommandBuild.testModule
import org.scalatest.mill.ResolvingTestCommandBuild.testModuleOffTheJvm

final class ModuleSelectorFailuresSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with BuildSteps
    with TestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private val report: String = "report.json"

  Feature("The test command fails before any test starts unless given module selectors that each resolve to JVM test modules") {

    Scenario("The test command given nosuch.test, one resolving to no module, fails before any test starts") {
      Given("the JVM module core, which is not a test module, and its JVM test module core.test, holding AddSuite")
      val world = TestCommandWorld.selectingAmong(
        Seq(notATestModule("core"), testModule("core.test")),
        "core.test" -> Seq(SampleSuite("AddSuite", Seq(SampleTest("adds"))))
      )
      When("the test command is given nosuch.test")
      val result = world.testCommand.execute("nosuch.test")

      Then("the test command fails before any test starts")
      result.isLeft shouldBe true
      world.build.ran shouldBe empty

      And("the console holds the test command's rejection: Module selector nosuch.test resolves to no module: ")
      failureMessageOf(result) should include("Module selector nosuch.test resolves to no module: ")

      And("the console holds no line of human-readable output")
      world.testCommand.stdout shouldBe empty
    }
  }

  Feature("Modules the test command cannot run") {

    Scenario("Module selectors alpha.test, util and tool") {
      val world = givenTheBuild()
      Given("the build also has the JVM modules util and tool, neither of which is a test module or holds a module")
      When("the test command is invoked with the module selectors alpha.test util tool")
      val result = world.testCommand.execute("alpha.test", "util", "tool", "-fJ", world.outputFiles.pathOf(report).toString)

      Then("Mill reports that the test command failed, with a message naming the module selectors util and tool")
      failureMessageOf(result) should (include("Module selector util resolves to no test module") and include("Module selector tool resolves to no test module"))

      shouldStartNoTestAndWriteNoConsolidatedOutput(world, report)
    }
  }

  /** The background, in a build that also has the JVM modules util and tool, which are not test modules. */
  private def givenTheBuild(): TestCommandWorld = {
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
        Seq("alpha", "util", "tool").map(notATestModule),
      "alpha.test" -> Seq(SampleSuite("Alpha1", Seq(SampleTest("fast"))))
    )
    world.outputFiles.addFile(report)
    And("the test command is invoked as mill -j 2 scalatest/test <selectors> -fJ <report>, each argument reaching mill exactly as written, with no shell expansion")
    world
  }
}
