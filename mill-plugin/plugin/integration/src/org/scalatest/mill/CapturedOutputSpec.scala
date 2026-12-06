package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag

final class CapturedOutputSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with SharedFixtureBuilds {

  private val calculatorSuiteOutput: Seq[String] = Seq(
    "[core.test]",
    "  Run 1:",
    "    CalculatorSuite:",
    "      - adds two numbers",
    "    [stdout] dividing now"
  )

  private val colourMarkedCalculatorSuiteOutput: Seq[String] = Seq(
    "{cyan}[core.test]{reset}",
    "  {cyan}Run 1:{reset}",
    "    {green}CalculatorSuite:{reset}",
    "      {green}- adds two numbers{reset}",
    "    [stdout] dividing now"
  )

  private def withSuitesUnderMillsDaemon[A](suites: String*)(test: FixtureBuild => A): A =
    withFixtureBuild(FixtureName.capturedOutput, daemonMode = true) { build =>
      build.addSuites(suites*)
      build.compileTestModules("core.test")
      test(build)
    }

  private val sharedCapturedOutputBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.capturedOutput, WorkspaceReset.fixtureFiles(os.sub / "core" / "test" / "src" / "samples"))(_ => ())

  private def inSharedBuildWithSuites[A](suites: String*)(test: FixtureBuild => A): A =
    sharedCapturedOutputBuild.use { build =>
      build.addSuites(suites*)
      build.compileTestModules("core.test")
      test(build)
    }

  Feature("Human-readable output of a run") {
    info("The test command shows each run on Mill's console under its module's line. Under each run are its suites, its tests and the lines its worker wrote.")

    Rule("What a run's worker writes to stdout and stderr is shown under the run's heading, such as `Run 1:`") {
      Scenario("A test's stdout line is shown under Run 1:, with Mill's daemon", AreaTag.Capture) {
        val result = withSuitesUnderMillsDaemon("CalculatorSuite") { build =>
          Given("CalculatorSuite, whose one test writes dividing now to stdout and succeeds, at Mill's default testLogLevel")
          And("Mill colours its console output")
          When("the test command runs core.test")
          build.runTestCommandWithColour("core.test")
        }

        Then("the human-readable output is the module's line, then Run 1: holding the suite and then the line")
        withClue(result.debugString) {
          result.treeLines shouldBe calculatorSuiteOutput
        }
      }
    }

    Rule("The human-readable output on stdout is coloured whether or not Mill colours its own console output") {
      Scenario("The human-readable output is the same, colours included, with Mill's colour on and off", AreaTag.Capture) {
        val outputs = inSharedBuildWithSuites("CalculatorSuite") { build =>
          Given("CalculatorSuite, whose one test writes dividing now to stdout and succeeds")
          When("the test command runs core.test once with Mill's --color true and once with Mill's --color false")
          Seq("true", "false").map(colour => colour -> build.runTestCommandWithMillArguments(Seq("--ticker", "true", "--color", colour))("core.test"))
        }

        outputs.foreach { case (colour, result) =>
          Then(s"under --color $colour, the human-readable output, with Mill's prefix and every ANSI escape sequence removed from each line, is the module's line, then Run 1: holding the suite and the test's line")
          withClue(result.debugString) {
            result.treeLines shouldBe calculatorSuiteOutput
          }

          And(s"under --color $colour, [core.test] and Run 1: are cyan, - adds two numbers is green and [stdout] dividing now is uncoloured")
          withClue(result.debugString) {
            result.colourMarkedTreeLines shouldBe colourMarkedCalculatorSuiteOutput
          }
        }
      }
    }
  }
}
