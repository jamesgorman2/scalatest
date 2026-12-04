package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should

private[mill] trait BuildSteps { this: GivenWhenThen & should.Matchers =>

  protected val unresolvedDependency: String = "com.example:absent_3:0.0.1"

  protected val resolutionFailure: String = s"Resolution failed for 1 modules:\n--------------------------------------------\n  $unresolvedDependency \n\tnot found"

  protected def givenTheBackground(): TestCommandWorld = {
    givenABuildThatAddsThePlugin()
    And(
      "the build's JVM test module core.test tests with com.edc::scalatest at that release and holds the suite StackSuite, " +
        "an AnyFunSuite whose test pushes succeeds and whose test pops fails"
    )
    val world = TestCommandWorld.withSuites("core.test" -> Seq(SampleSuite.stackSuite))
    andEachArgumentReachesMillAsWritten()
    world
  }

  protected def givenABuildThatAddsThePlugin(): Unit =
    Given("a Mill 1.3.1 build that adds the Mill plugin, at the release of this fork under test, as the entry com.edc::scalatest-mill of its build.mill header's mvnDeps")

  protected def andEachArgumentReachesMillAsWritten(): Unit =
    And("each argument of a mill command line reaches mill exactly as written, with no shell expansion")

  protected def givenCoreTestHoldsCalculatorSuite(): TestCommandWorld = {
    Given("core.test holds CalculatorSuite, whose test adds two numbers writes dividing now to stdout")
    TestCommandWorld.withSuites("core.test" -> Seq(SampleSuite.calculatorSuite))
  }

  protected def theBuildHasTheJvmTestModules(keyword: String => Unit, addJvmTestModules: Seq[String] => Unit, modules: String*): Unit = {
    keyword(s"the build has the JVM test module${ if (modules.size == 1) "" else "s" } ${ BuildSteps.named(modules) }")
    addJvmTestModules(modules)
  }

  protected def hasTheTestWhichSucceeds(keyword: String => Unit, world: TestCommandWorld, module: String, test: String): Unit = {
    keyword(s"`$module` has the test `$test`, which succeeds")
    world.changeBuild(_.withTestWhichSucceeds(ModuleName(module), test))
  }

  protected def failsToResolveItsDependencies(keyword: String => Unit, world: TestCommandWorld, module: String): Unit = {
    keyword(s"`$module` fails to resolve its dependencies")
    world.changeBuild(_.withCheckFailing(ModuleName(module), resolutionFailure))
  }

  protected def failsToCompile(keyword: String => Unit, world: TestCommandWorld, module: String): Unit = {
    keyword(s"`$module` fails to compile")
    world.changeBuild(_.withUpstreamFailure(ModuleName(module), compileFailureOf(module)))
  }

  protected def compileFailureOf(module: String): String = UpstreamTaskFailure.of(TaskName(s"$module.compile"), "Compilation failed")

  protected def neitherTestShouldHaveRun(keyword: String => Unit, world: TestCommandWorld): Unit = {
    keyword("neither pushes nor pops should have run")
    world.build.testsRun.names should contain noneOf ("pushes", "pops")
  }

  protected def theTestShouldHaveRun(keyword: String => Unit, world: TestCommandWorld, test: String): Unit = {
    keyword(s"the test $test should have run")
    shouldHaveRun(world, test)
  }

  protected def shouldHaveRun(world: TestCommandWorld, test: String): Unit = world.build.testsRun.names should contain(test)
}

private[mill] object BuildSteps {

  def named(modules: Seq[String]): String = EnglishList.of(modules.map(module => s"`$module`"))
}
