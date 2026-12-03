package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.RecordingTestCommandBuild.jvmModule
import scala.collection.mutable

final class FailuresAttachedToTheRootSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with TestCommandInvocationSteps {

  private val report: String = "report.json"

  private val compileFailureOfCoreTest: String = UpstreamTaskFailure.of(TaskName("core.test.compile"), "Compilation failed")

  private val unresolvedDependency: String = "com.example:absent_3:0.0.1"

  /** The build and the test command that a scenario's steps describe. The test command writes its JSON output to `report`. */
  private final class World {

    private val modules = mutable.Buffer("core.test")
    private val checkFailures = mutable.Map.empty[ModuleName, String]
    private val upstreamFailures = mutable.Map.empty[ModuleName, String]
    private val selectors = mutable.Buffer.empty[String]
    private var evaluation: RecordingTestCommandBuild => TestCommandBuild[Unit] = identity

    val outputFiles: WorkspaceOutputFiles = new WorkspaceOutputFiles

    lazy val testCommand: TestCommandUnderTest = {
      // The modules are in name order, so the test command reads api.test's failure before core.test's.
      val build = new RecordingTestCommandBuild(
        modules.sorted.map(jvmModule).toSeq,
        checkFailures = checkFailures.toMap,
        upstreamFailures = upstreamFailures.toMap
      )
      new TestCommandUnderTest(evaluation(build), outputFiles.targetAt)
    }

    def addModule(name: String): Unit = modules += name

    def failCheckOf(module: String, message: String): Unit = checkFailures(ModuleName(module)) = message

    def failUpstreamOfTheTestsOf(module: String, failure: String): Unit = upstreamFailures(ModuleName(module)) = failure

    def select(moduleSelectors: Seq[String]): Unit = selectors ++= moduleSelectors

    def evaluateWith(stub: RecordingTestCommandBuild => TestCommandBuild[Unit]): Unit = evaluation = stub

    def runTheTestCommand(): Either[TestCommandFailure, Unit] = testCommand.execute((selectors.toSeq :+ "-fJ" :+ outputFiles.pathOf(report).toString)*)

    def json: JsonOutputRoot = outputFiles.jsonRoot(report)
  }

  private def givenTheBuildHasCoreTest(): World = {
    Given("the build has the JVM test module `core.test`")
    new World
  }

  private def theBuildHasTheModule(keyword: String => Unit, world: World, module: String): Unit = {
    keyword(s"the build has the JVM test module `$module`")
    world.addModule(module)
  }

  private def failsToResolveItsDependencies(keyword: String => Unit, world: World, module: String): Unit = {
    keyword(s"`$module` fails to resolve its dependencies")
    world.failCheckOf(module, s"Resolution failed for 1 modules:\n--------------------------------------------\n  $unresolvedDependency \n\tnot found")
  }

  private def coreTestFailsToCompile(keyword: String => Unit, world: World): Unit = {
    keyword("`core.test` fails to compile")
    world.failUpstreamOfTheTestsOf("core.test", compileFailureOfCoreTest)
  }

  private def priyaIsRunningTheTestCommandOn(keyword: String => Unit, world: World, modules: String*): Unit = {
    keyword(s"Priya is running the test command on ${EnglishList.of(modules.map(module => s"`$module`"))}")
    world.select(modules)
  }

  private def whenMillsEvaluationThrows(world: World, thrown: Throwable, description: String): Either[TestCommandFailure, Unit] = {
    When(s"Mill's evaluation of the selected modules' tests throws $description")
    world.evaluateWith(ThrowingTestCommandBuild.evaluationThrowing(_, thrown))
    world.runTheTestCommand()
  }

  private def whenMillsEvaluationThrowsAnException(world: World): Either[TestCommandFailure, Unit] =
    whenMillsEvaluationThrows(world, new IllegalStateException("evaluator lost"), "an exception")

  private def moduleShouldHaveAFailureAttachedThatShows(world: World, module: String, description: String, text: String): Unit = {
    Then(s"`$module` should have a failure attached that shows $description")
    atLeast(1, world.json.moduleNode(ModuleName(module)).failureMessages) should include(text)
  }

  Feature("Failures attached to the root") {

    Scenario("The exception that Mill's evaluation throws is attached to the root") {
      val world = givenTheBuildHasCoreTest()
      priyaIsRunningTheTestCommandOn(Given, world, "core.test")

      whenMillsEvaluationThrows(world, new IllegalStateException("evaluator lost"), "an exception with the message `evaluator lost`")

      Then("the root should have a failure attached that shows `evaluator lost`")
      atLeast(1, world.json.failureMessages) should include("evaluator lost")
    }

    Scenario("A fatal error that Mill's evaluation throws leaves no consolidated output") {
      val world = givenTheBuildHasCoreTest()
      priyaIsRunningTheTestCommandOn(Given, world, "core.test")

      intercept[OutOfMemoryError] {
        whenMillsEvaluationThrows(world, new OutOfMemoryError("Java heap space"), "an out-of-memory error")
      }

      Then("the test command should write no consolidated output")
      world.outputFiles.exists(report) shouldBe false
      world.testCommand.stdout shouldBe empty
    }

    Scenario("A module whose dependencies failed to resolve has that failure attached after a root failure") {
      val world = givenTheBuildHasCoreTest()
      theBuildHasTheModule(Given, world, "api.test")
      failsToResolveItsDependencies(And, world, "api.test")
      priyaIsRunningTheTestCommandOn(And, world, "core.test", "api.test")

      whenMillsEvaluationThrowsAnException(world)

      moduleShouldHaveAFailureAttachedThatShows(world, "api.test", "the error of resolving its dependencies", unresolvedDependency)
    }

    Scenario("A module's compile failure is attached though checking another module for its own failure throws") {
      val world = givenTheBuildHasCoreTest()
      theBuildHasTheModule(Given, world, "api.test")
      coreTestFailsToCompile(And, world)
      priyaIsRunningTheTestCommandOn(And, world, "core.test", "api.test")

      When("Mill throws an exception while the test command checks `api.test` for its own failure")
      world.evaluateWith(ThrowingTestCommandBuild.failureReadThrowing(_, ModuleName("api.test"), new IllegalStateException("results lost")))
      world.runTheTestCommand()

      moduleShouldHaveAFailureAttachedThatShows(world, "core.test", "the error of compiling it", compileFailureOfCoreTest)
    }

    Scenario("Mill's report of the failed test command names the failed root") {
      val world = givenTheBuildHasCoreTest()
      priyaIsRunningTheTestCommandOn(Given, world, "core.test")

      val result = whenMillsEvaluationThrowsAnException(world)

      Then("Mill's report that the test command failed should name the root as failed")
      failureMessageOf(result) should (startWith("The root") and endWith("failed"))
    }

    Scenario("Mill's report of a failed module leaves out the root") {
      val world = givenTheBuildHasCoreTest()
      coreTestFailsToCompile(Given, world)

      When("Priya runs the test command on `core.test`")
      world.select(Seq("core.test"))
      val result = world.runTheTestCommand()

      Then("Mill's report that the test command failed should not name the root")
      failureMessageOf(result) should not include "root"
    }
  }
}
