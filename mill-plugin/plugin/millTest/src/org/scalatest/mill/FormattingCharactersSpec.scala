package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class FormattingCharactersSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with BuildSteps with ScalatestCommandInvocationSteps {

  private val moduleDescription: String = "the module core.test"

  private val moduleLine: String = "[core.test]"

  private val stackSpec: SampleSuite = SampleSuite("StackSpec", Seq(SampleTest("pushes"), SampleTest("pops", failureMessage = Some("the stack was empty"))))

  private def givenTheStackSpecBackground(world: ScalatestCommandWorld): Unit = {
    givenABuildThatAddsThePlugin()
    And(
      "the build's JVM test module core.test tests with com.edc::scalatest at that release and holds the suite StackSpec, " +
        "an AnyFunSpec whose scope A stack holds the test pushes, which succeeds, and the test pops, which fails"
    )
    world.build.addTestModule("core.test", ScenarioTestModule(suites = Seq(stackSpec)))
    andEachArgumentReachesMillAsWritten()
  }

  private def withDurationsReplaced(line: String): String = line.replaceAll("""(\d+ seconds?, )?\d+ milliseconds?|\d+ seconds?""", "<duration>")

  Feature("Formatting characters") {

    Scenario(s"With d, the line for $moduleDescription ends with its duration") {
      ScalatestCommandWorld.within { world =>
        givenTheStackSpecBackground(world)
        val run = whenInvokedWith(world)("-oHd")
        val linesForTheModule = run.stdoutWithoutColourOrIndent.filter(line => line == moduleLine || line.startsWith(s"$moduleLine "))

        Then(
          s"in the human-readable output on stdout, the line for $moduleDescription should be $moduleLine followed by a space and the duration of " +
            s"$moduleDescription in parentheses, such as $moduleLine (12 milliseconds)"
        )
        linesForTheModule.map(withDurationsReplaced) shouldBe Seq(s"$moduleLine (<duration>)")
      }
    }
  }
}
