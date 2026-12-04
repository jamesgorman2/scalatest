package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag

final class CapturedOutputSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with SharedFixtureBuilds {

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
      test(build)
    }

  private val sharedCapturedOutputBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.capturedOutput, WorkspaceReset.fixtureFiles(os.sub / "core" / "test" / "src" / "samples"))(_ => ())

  private def inSharedBuildWithSuites[A](suites: String*)(test: FixtureBuild => A): A =
    sharedCapturedOutputBuild.use { build =>
      build.addSuites(suites*)
      test(build)
    }

  Feature("A run's line holds what its worker wrote to stdout and stderr") {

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

  Feature("Human-readable output on stdout is coloured whether or not Mill colours its own console output") {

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

  Feature("The test command's own output is captured against the root") {

    // The first serialization of `flakyInput`'s value throws, so Mill writes a warning naming the input to
    // `SystemStreams.current`'s stderr on the thread that evaluates the input. With one job, that is the test command's
    // own thread, and the run evaluation, inside the consolidation, is the only evaluation that reaches the module's
    // `forkEnv`.
    val flakyValue = Seq(
      "final case class FlakyValue(value: String)",
      "",
      "object FlakyValue {",
      "  private val serializations = new java.util.concurrent.atomic.AtomicInteger(0)",
      "",
      "  given flakyValueReadWriter: upickle.ReadWriter[FlakyValue] =upickle.readwriter[String].bimap[FlakyValue](",
      "    flaky => {",
      "      if (serializations.getAndIncrement() == 0) throw new IllegalStateException(\"not yet serializable\")",
      "      flaky.value",
      "    },",
      "    FlakyValue(_)",
      "  )",
      "}"
    ).mkString("\n")

    Scenario("A line the test command's own thread writes to stderr while the consolidation is open is in the root's output", AreaTag.Capture) {
      val json = withFixtureBuild(FixtureName.capturedOutput) { build =>
        Given("the test command's own task writes a line naming core.test.flakyInput to stderr while the consolidation is open")
        build.addSuites("AddSuite")
        build.appendToBuild(flakyValue)
        build.addToTestModule(
          "def flakyInput = Task.Input { FlakyValue(\"flaky\") }",
          "def forkEnv = Task { super.forkEnv() ++ Map(\"FLAKY\" -> flakyInput().value) }"
        )
        When("the test command runs core.test")
        val result = build.runTestCommandWithMillArguments(FixtureBuild.jobsArguments(1))("core.test", "-fJ", build.jsonOutputFile.toString)
        build.resultAndJsonOutput(result)._2
      }

      Then("the root's output should hold the line naming core.test.flakyInput on stderr")
      withClue(s"in ${ujson.write(json.raw, indent = 2)}\n") {
        json.stderrLines.filter(_.contains("core.test.flakyInput")) should have size 1
      }
    }
  }

  Feature("A run reaches the console only through the human-readable output") {

    Scenario("A task named before the test command keeps its output on the console, outside the human-readable output", AreaTag.Capture) {
      val result = inSharedBuildWithSuites("AddSuite") { build =>
        Given("AddSuite, and the build's task banner, which writes building banner to stdout")
        When("one mill command runs banner and then the test command, with Mill's ticker on")
        build.runTestCommandWithMillArguments(Seq("--ticker", "true", "banner", "+"))("core.test")
      }

      Then("the console holds building banner outside the human-readable output, with Mill's prefix")
      val bannerLines = result.consoleLinesOutsideHumanReadableOutput.filter(_.endsWith("building banner"))
      withClue(result.debugString) {
        bannerLines should have size 1
        TestCommandResult.millPrefix.findPrefixOf(bannerLines.head) shouldBe defined
      }

      And("the human-readable output is the module's line with AddSuite and its test under it, then the summary line")
      withClue(result.debugString) {
        result.treeLines shouldBe Seq("[core.test]", "  AddSuite:", "    - adds")
        result.summaryLine shouldBe Some(
          "Suites: 1 of 1 completed, 0 aborted. Tests: 1 of 1 run: succeeded 1, failed 0, canceled 0, ignored 0, pending 0"
        )
      }
    }
  }
}
