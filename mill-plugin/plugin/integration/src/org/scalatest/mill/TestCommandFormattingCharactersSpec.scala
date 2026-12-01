package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.HumanReadable

@HumanReadable
final class TestCommandFormattingCharactersSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with SharedFixtureBuilds
    with FixtureBuildSteps
    with CoreTestCommandStep {

  private val sharedStackSpecBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.formattingCharacters, WorkspaceReset.noModuleFolders)(addStackSpec)

  private def withStackSpecBuild[A](test: FixtureBuild => A): A =
    withFixtureBuild(FixtureName.formattingCharacters) { build =>
      addStackSpec(build)
      test(build)
    }

  private def addStackSpec(build: FixtureBuild): Unit = build.addSuites("StackSpec")

  private def givenTheBackground(): Unit = {
    givenABuildThatAddsTheMillPlugin()
    And(
      "the build's JVM test module core.test tests with com.edc::scalatest at that release and holds the suite StackSpec, " +
        "an AnyFunSpec whose scope A stack holds the test pushes, which succeeds, and the test pops, which fails"
    )
    andEachArgumentReachesMillAsWritten()
  }

  private val moduleDescription: String = "the module core.test"

  private val moduleLine: String = "[core.test]"

  private def linesForTheModule(result: TestCommandResult): Seq[String] =
    result.treeLines.map(_.trim).filter(printed => printed == moduleLine || printed.startsWith(s"$moduleLine "))

  Feature("Formatting characters") {

    Scenario(s"With d, the line for $moduleDescription ends with its duration") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-oHd")(build.runTestCommand)

        Then(
          s"in the human-readable output on stdout, the line for $moduleDescription should be $moduleLine followed by a space and the duration of " +
            s"$moduleDescription in parentheses, such as $moduleLine (12 milliseconds)"
        )
        withClue(result.debugString) {
          linesForTheModule(result).map(Durations.replaced) shouldBe Seq(s"$moduleLine (<duration>)")
        }
      }
    }

    Scenario(s"With d, the line for $moduleDescription, which has no duration, is unchanged") {
      withStackSpecBuild { build =>
        givenTheBackground()
        And("core.test fails to compile")
        build.addSuites("DoesNotCompile")
        val result = whenInvokedWith("-oHd")(build.runTestCommand)

        Then(s"in the human-readable output on stdout, the line for $moduleDescription should be $moduleLine")
        withClue(result.debugString) {
          linesForTheModule(result) shouldBe Seq(moduleLine)
        }
      }
    }
  }
}
