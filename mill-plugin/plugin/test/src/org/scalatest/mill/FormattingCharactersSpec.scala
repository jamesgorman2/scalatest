package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.StubTestCommandBuild.jvmModule

final class FormattingCharactersSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with BuildSteps with TestCommandInvocationSteps {

  private val moduleDescription: String = "the module core.test"

  private val moduleLine: String = "[core.test]"

  private def givenTheStackSpecBackground(): Unit = {
    givenABuildThatAddsThePlugin()
    And(
      "the build's JVM test module core.test tests with com.edc::scalatest at that release and holds the suite StackSpec, " +
        "an AnyFunSpec whose scope A stack holds the test pushes, which succeeds, and the test pops, which fails"
    )
    andEachArgumentReachesMillAsWritten()
  }

  private def linesForTheModule(world: TestCommandWorld): Seq[String] =
    world.testCommand.stdoutWithoutColourOrIndent.filter(printed => printed == moduleLine || printed.startsWith(s"$moduleLine "))

  Feature("Formatting characters") {

    Scenario(s"With d, the line for $moduleDescription, which has no duration, is unchanged") {
      givenTheStackSpecBackground()
      And("core.test fails to compile")
      val world = TestCommandWorld.withSuites().withBuild { _ =>
        new StubTestCommandBuild(
          Seq(jvmModule("core.test")),
          runFailures = Map(ModuleName("core.test") -> UpstreamTaskFailure.of("core.test.compile", "Compilation failed")),
          selection = StubTestCommandBuild.modulesTheSelectorsName
        )
      }
      whenInvokedWith(world)("-oHd")

      Then(s"in the human-readable output on stdout, the line for $moduleDescription should be $moduleLine")
      linesForTheModule(world) shouldBe Seq(moduleLine)
    }
  }
}
