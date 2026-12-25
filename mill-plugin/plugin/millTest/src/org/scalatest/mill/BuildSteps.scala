package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should

private[mill] trait BuildSteps extends JvmTestModulesSteps with BackgroundSteps { this: GivenWhenThen & should.Matchers =>

  protected val unresolvedDependency: String = "com.example:absent_3:0.0.1"

  protected val stackSuite: SampleSuite = SampleSuite("StackSuite", Seq(SampleTest("pushes"), SampleTest("pops", failureMessage = Some("the stack was empty"))))

  protected val calculatorSuite: SampleSuite = SampleSuite("CalculatorSuite", Seq(SampleTest("adds two numbers", stdoutLines = Seq("dividing now"))))

  protected def givenTheBackground(world: ScalatestCommandWorld): Unit = {
    givenABuildThatAddsThePlugin()
    And(
      "the build's JVM test module core.test tests with com.edc::scalatest at that release and holds the suite StackSuite, " +
        "an AnyFunSuite whose test pushes succeeds and whose test pops fails"
    )
    world.build.addTestModule("core.test", ScenarioTestModule(suites = Seq(stackSuite)))
    andEachArgumentReachesMillAsWritten()
  }

  protected def givenCoreTestHoldsCalculatorSuite(world: ScalatestCommandWorld): Unit = {
    Given("core.test holds CalculatorSuite, whose test adds two numbers writes dividing now to stdout")
    world.build.addTestModule("core.test", ScenarioTestModule(suites = Seq(calculatorSuite)))
  }

  protected def hasTheTestWhichSucceeds(keyword: String => Unit, world: ScalatestCommandWorld, module: String, test: String): Unit = {
    keyword(s"`$module` has the test `$test`, which succeeds")
    world.addTest(module, SampleTest(test))
  }

  protected def failsToResolveItsDependencies(keyword: String => Unit, world: ScalatestCommandWorld, module: String): Unit = {
    keyword(s"`$module` fails to resolve its dependencies")
    world.build.changeTestModule(module)(testModule => testModule.copy(dependencies = testModule.dependencies :+ unresolvedDependency))
  }

  protected def failsToCompile(keyword: String => Unit, world: ScalatestCommandWorld, module: String): Unit = {
    keyword(s"`$module` fails to compile")
    world.build.changeTestModule(module)(_.copy(compileFailure = Some("Compilation failed")))
  }

  /** The failure of a module that `failsToCompile`. */
  protected def compileFailureOf(module: String): String = s"$module.compile Compilation failed"

  protected def neitherTestShouldHaveRun(keyword: String => Unit, world: ScalatestCommandWorld): Unit = {
    keyword("neither pushes nor pops should have run")
    world.build.testsRun shouldBe empty
  }
}
