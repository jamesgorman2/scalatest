package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.arguments.Arguments
import org.scalatest.arguments.ParallelRunArgument
import org.scalatest.arguments.ParallelRunArgument.ThreadCount
import org.scalatest.events.TestClassName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.arguments.ConsoleOutputArgument
import org.scalatest.mill.arguments.ConsolidationArguments
import org.scalatest.mill.arguments.ConsolidationReporterArgument.Progress
import org.scalatest.mill.arguments.ModuleSelectorArgument
import org.scalatest.mill.output.ProgressOutput
import scala.concurrent.duration.Duration
import scala.concurrent.duration.DurationInt
import scala.concurrent.duration.FiniteDuration

final class ProgressOutputSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with ProgressOutputFixture {

  /**
   * @param terminal  where the console output goes
   * @param interval  the shortest time between two changes of the output while the tests run
   * @param arguments the arguments that choose the output, given its reporter and characters
   * @param textOf    the lines of the output, with any colour
   */
  private final case class Output(
      name: String,
      terminal: Terminal,
      interval: FiniteDuration,
      arguments: String => Seq[String],
      textOf: InMemoryBuild => Seq[String]
  ) {

    def mostOfInterval: FiniteDuration = interval * 9 / 10

    def linesOn(build: InMemoryBuild): Seq[String] = HumanReadableLines.withoutColourOrIndent(textOf(build))

    def linesGainedDuring(build: InMemoryBuild)(step: => Unit): Seq[String] = {
      val earlierLines = linesOn(build)
      step
      linesOn(build).drop(earlierLines.size)
    }
  }

  private final case class Mistake(description: String, moduleSelector: String, testArguments: Arguments.Parsed = Arguments.Parsed())

  private val discoveryMessage: String = "Discovering Suites to run..."

  private val finalCounts: String = "Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded"

  private val countsOfZero: String = "Suites: 0/0. Tests: 0/0"

  private val progressFilePath: os.SubPath = os.sub / "progress.txt"

  private val console: Output =
    Output("a console that cannot redraw", Terminal.withTickerOff, interval = 10.seconds, reporter => Seq(s"-o$reporter"), _.stdoutLines)

  private val liveConsole: Output =
    Output(
      "a console that can redraw",
      Terminal.live,
      interval = ProgressOutput.shortestGap,
      reporter => Seq(s"-o$reporter"),
      build => build.stdoutLines ++ build.progressLines
    )

  private val progressFile: Output =
    Output(
      "a progress file",
      // A file gains whole lines, even where the console can redraw.
      Terminal.live,
      interval = 1.second,
      reporter => Seq(s"-f$reporter", progressFilePath.toString),
      _.linesOf(progressFilePath)
    )

  private val terseFile: Output =
    Output(
      "a terse file",
      Terminal.live,
      interval = ProgressOutput.shortestGap,
      reporter => Seq(s"-f${ reporter }t", terseFilePath.toString),
      _.linesOf(terseFilePath)
    )

  private val outputsThatCannotRedraw: Seq[Output] = Seq(console, progressFile)

  private val outputsThatShowCounts: Seq[Output] = outputsThatCannotRedraw :+ liveConsole

  private val mistakes: Seq[Mistake] = Seq(
    Mistake(
      "an argument that `scalatest/test` does not take",
      moduleSelector = core.value,
      // The argument is `-PS4`. On a command line, the parser rejects it before any output is set up.
      testArguments = Arguments.Parsed(parallelRunArgument = Some(ParallelRunArgument(sortsSuites = true, ThreadCount.Fixed(4))))
    ),
    Mistake("a module selector that names no test module", moduleSelector = "core")
  )

  /** Runs `scalatest/test` on one module, whose only suite has started. */
  private def withRunningSuite(output: Output, testCount: Int, reporter: String = "P")(test: (InMemoryBuild, InMemoryTestWorker) => Unit): Unit =
    InMemoryBuild.withinTerminal(output.terminal)(moduleWithTests(core, testCount)) { build =>
      test(build, runScalatestTestUntilFirstSuiteStarts(build, output.arguments(reporter)*))
    }

  /** Runs the checks of two modules. The first has 12 test classes, which are not yet known. */
  private def withWaitingTestClasses(output: Output)(test: InMemoryBuild => Unit): Unit = {
    val twelveTestClasses = (1 to 12).map(number => InMemoryTestClass.withOneTest(TestClassName(s"samples.Suite$number")))
    val modules = Seq(moduleWithTestClasses(core, twelveTestClasses*), moduleWithTests(app, testCount = 1))
    InMemoryBuild.withinTerminal(output.terminal)(modules*) { build =>
      build.startScalatestTest(Seq(core.value, app.value) ++ output.arguments("P")*)
      build.runChecks()
      test(build)
    }
  }

  private def runScalatestTestUntilFirstSuiteStarts(build: InMemoryBuild, arguments: String*): InMemoryTestWorker = {
    build.startScalatestTest(core.value +: arguments*)
    build.runChecks()
    build.startFirstTestClass(core)
  }

  /**
   * Moves the time forward by `duration`, but does not run the tick that is due at its end. That tick then sees what the test
   * does next.
   */
  private def advanceWithoutLastTick(build: InMemoryBuild, duration: FiniteDuration): Unit = {
    build.advance(duration - ProgressOutput.shortestGap)
    build.tickScheduler.spend(ProgressOutput.shortestGap)
  }

  private def runDueTick(build: InMemoryBuild): Unit = build.advance(Duration.Zero)

  /** The output gains a line with the latest counts at the next tick, and then `ago` passes. */
  private def gainCountsLine(build: InMemoryBuild, ago: FiniteDuration): Unit = {
    advanceToNextTick(build)
    build.advance(ago)
  }

  /** The only suite has started, and none of its 2 tests has ended. */
  private def givenTheProgressLineShowsNoTestEnded(keyword: String => Unit, build: InMemoryBuild): Unit = {
    keyword("the progress line shows `Suites: 0/1. Tests: 0/2`")
    advanceToNextTick(build)
    build.showPromptChanges()
  }

  private def whenATestSucceeds(worker: InMemoryTestWorker): Unit = {
    When("a test succeeds")
    succeedNextTests(worker, 1)
  }

  private def thenTheSameLineShouldShowOneSuccess(build: InMemoryBuild): Unit = {
    Then("the same line should show `Suites: 0/1. Tests: 1/2: 1 succeeded`")
    advanceToNextTick(build)
    build.progressLines shouldBe Seq("Suites: 0/1. Tests: 1/2: 1 succeeded")
  }

  Feature("Progress output") {

    Rule("A console that can redraw shows the latest counts in one line") {

      Scenario("The progress line changes in place") {
        withRunningSuite(liveConsole, testCount = 2) { (build, worker) =>
          givenTheProgressLineShowsNoTestEnded(Given, build)
          whenATestSucceeds(worker)
          thenTheSameLineShouldShowOneSuccess(build)
        }
      }

      Scenario("Mill's own progress stays on the console") {
        withRunningSuite(liveConsole, testCount = 2) { (build, worker) =>
          // Nothing to do: the prompt of this terminal has room for 12 lines below Mill's header.
          Given("the terminal has room for Mill's header, the progress line and a line for each task that is running")

          givenTheProgressLineShowsNoTestEnded(And, build)
          whenATestSucceeds(worker)
          advanceToNextTick(build)

          Then("the console should still show Mill's header")
          build.promptLines.head should include("mill scalatest/test")

          And("the console should still show Mill's line for each task that is running")
          exactly(1, build.promptLines) should include(build.selectedModule(core).testRun.toString)
        }
      }

      Scenario("The progress line starts with a prefix that names ScalaTest") {
        givenUnknownTestClasses(liveConsole.terminal) { build =>
          When("Priya runs the tests on a console that can redraw")
          build.startScalatestTest(Seq(core.value, app.value) ++ liveConsole.arguments("P")*)

          Then("the progress line should start with `scalatest]`")
          build.showPromptChanges()
          exactly(1, build.promptLines.filter(_.contains(discoveryMessage))) should startWith("scalatest]")
        }
      }
    }

    Rule("An output that cannot redraw gains a line when the counts change, at most once in each interval") {

      outputsThatCannotRedraw.foreach { output =>
        Scenario(s"A change after the interval adds a line at once: ${ output.name }") {
          withRunningSuite(output, testCount = 9) { (build, worker) =>
            Given(s"${ output.name } gained the line `Suites: 0/1. Tests: 1/9: 1 succeeded` ${ output.interval } ago")
            succeedNextTests(worker, 1)
            gainCountsLine(build, ago = output.interval)
            val earlierLines = output.linesOn(build)

            whenATestSucceeds(worker)

            Then(s"${ output.name } should gain the line `Suites: 0/1. Tests: 2/9: 2 succeeded` at once")
            output.linesGainedDuring(build)(advanceToNextTick(build)) shouldBe Seq("Suites: 0/1. Tests: 2/9: 2 succeeded")

            And(s"the earlier lines of ${ output.name } should be unchanged")
            output.linesOn(build).take(earlierLines.size) shouldBe earlierLines
          }
        }
      }

      Seq(
        "the console's output sent to a file" -> Terminal.withoutKnownWidth,
        "Mill's ticker turned off at a terminal" -> Terminal.withTickerOff
      ).foreach { (setting, terminal) =>
        Scenario(s"A console that Mill cannot redraw gains a new line: $setting") {
          withRunningSuite(console.copy(terminal = terminal), testCount = 9) { (build, worker) =>
            Given(s"Priya is running the tests with $setting")

            And("the console gained the line `Suites: 0/1. Tests: 1/9: 1 succeeded` 10 seconds ago")
            succeedNextTests(worker, 1)
            gainCountsLine(build, ago = 10.seconds)

            whenATestSucceeds(worker)

            Then("the console should gain the line `Suites: 0/1. Tests: 2/9: 2 succeeded`")
            console.linesGainedDuring(build)(advanceToNextTick(build)) shouldBe Seq("Suites: 0/1. Tests: 2/9: 2 succeeded")
          }
        }
      }

      outputsThatCannotRedraw.foreach { output =>
        Scenario(s"A change within the interval waits for the interval to end: ${ output.name }") {
          withRunningSuite(output, testCount = 9) { (build, worker) =>
            Given(s"the last counts line of ${ output.name } was written ${ output.mostOfInterval } ago")
            advanceToNextTick(build)
            advanceWithoutLastTick(build, output.mostOfInterval)

            whenATestSucceeds(worker)

            Then(s"${ output.name } should not gain a line until ${ output.interval } after that line")
            val restOfInterval = output.interval - output.mostOfInterval
            output.linesGainedDuring(build)(build.advance(restOfInterval - ProgressOutput.shortestGap)) shouldBe empty
            output.linesGainedDuring(build)(advanceToNextTick(build)) should have size 1
          }
        }
      }

      outputsThatCannotRedraw.foreach { output =>
        Scenario(s"Several changes within one interval add one line with the latest counts: ${ output.name }") {
          withRunningSuite(output, testCount = 9) { (build, worker) =>
            Given(s"the last line of ${ output.name } is `Suites: 0/1. Tests: 1/9: 1 succeeded`")
            succeedNextTests(worker, 1)
            advanceToNextTick(build)

            val linesGained = output.linesGainedDuring(build) {
              And("3 more tests have succeeded since that line")
              (1 to 3).foreach { _ =>
                build.advance(output.interval / 10)
                succeedNextTests(worker, 1)
              }

              When(s"${ output.interval } has passed since that line")
              build.advance(output.interval * 7 / 10)
            }

            Then(s"${ output.name } should gain only the line `Suites: 0/1. Tests: 4/9: 4 succeeded`")
            linesGained shouldBe Seq("Suites: 0/1. Tests: 4/9: 4 succeeded")
          }
        }
      }

      outputsThatCannotRedraw.foreach { output =>
        Scenario(s"Unchanged counts do not add a line: ${ output.name }") {
          withRunningSuite(output, testCount = 9) { (build, _) =>
            Given(s"the last line of ${ output.name } shows the latest counts")
            advanceToNextTick(build)

            When(s"${ output.interval } has passed since that line")
            val linesGained = output.linesGainedDuring(build)(build.advance(output.interval))

            Then(s"${ output.name } should not gain a line")
            linesGained shouldBe empty
          }
        }
      }
    }

    Rule("Progress output says that suites are being discovered until the first module's test classes are known") {

      outputsThatShowCounts.foreach { output =>
        Scenario(s"Progress output starts with the discovery message: ${ output.name }") {
          givenUnknownTestClasses(output.terminal) { build =>
            When(s"Priya runs the tests with progress output on ${ output.name }")
            build.startScalatestTest(Seq(core.value, app.value) ++ output.arguments("P")*)

            Then(s"${ output.name } should show `$discoveryMessage`")
            build.showPromptChanges()
            output.linesOn(build) should contain(discoveryMessage)
          }
        }
      }

      outputsThatCannotRedraw.foreach { output =>
        Scenario(s"The first counts follow the discovery message without waiting for the interval to end: ${ output.name }") {
          withWaitingTestClasses(output) { build =>
            Given(s"${ output.name } gained the line `$discoveryMessage` ${ output.mostOfInterval } ago")
            advanceWithoutLastTick(build, output.mostOfInterval)

            When("the 12 test classes of the first of 2 modules become known")
            build.launchTestWorkers(core)

            Then(s"${ output.name } should gain the line `Suites: 0/12+. Tests: 0/0+` at once")
            output.linesGainedDuring(build)(runDueTick(build)) shouldBe Seq("Suites: 0/12+. Tests: 0/0+")
          }
        }
      }

      Scenario("The first counts replace the discovery message on a console that can redraw") {
        withWaitingTestClasses(liveConsole) { build =>
          Given(s"the progress line shows `$discoveryMessage`")
          build.showPromptChanges()

          When("the 12 test classes of the first of 2 modules become known")
          build.launchTestWorkers(core)

          Then("the same line should show `Suites: 0/12+. Tests: 0/0+`")
          advanceToNextTick(build)
          build.progressLines shouldBe Seq("Suites: 0/12+. Tests: 0/0+")
        }
      }
    }

    Rule("Progress output starts only once the command is accepted") {

      mistakes.foreach { mistake =>
        Scenario(s"A command that is not accepted does not write progress output: ${ mistake.description }") {
          InMemoryBuild.within(moduleWithTests(core, testCount = 1)) { build =>
            Given("Priya chose progress output for the console")
            val consoleOutput = ConsolidationArguments(consoleOutputArgument = Some(ConsoleOutputArgument(Progress(Set.empty))))

            And("Priya chose a progress file at a path where no file exists")
            val bothOutputs = consoleOutput.withFileOutput(Progress(Set.empty), progressFilePath)

            When(s"Priya runs `scalatest/test` with ${ mistake.description }")
            build.startScalatestTest(bothOutputs.withModuleSelectors(Seq(ModuleSelectorArgument(mistake.moduleSelector))), mistake.testArguments)
            build.finish()

            Then("the console should not show progress output")
            console.linesOn(build).filter(line => line == discoveryMessage || line.startsWith("Suites: ")) shouldBe empty

            And("the progress file should not exist")
            build.hasWritten(progressFilePath) shouldBe false
          }
        }
      }
    }

    Rule("The end of the last module adds a counts line only where no human-readable output follows") {

      outputsThatShowCounts.foreach { output =>
        Scenario(s"Progress output alone ends with the final counts: ${ output.name }") {
          withRunningSuite(output, testCount = 2) { (build, worker) =>
            Given(s"Priya is running the tests with progress output alone on ${ output.name }")

            And("both tests of the only suite have succeeded")
            succeedNextTests(worker, 2)

            When("the last module ends")
            // The counts are final once the suite has ended, so a counts line can give them before the module ends.
            worker.finishTestClass()
            advanceToNextTick(build)
            build.finish()

            Then(s"the last line of ${ output.name } should be `$finalCounts`")
            output.linesOn(build).last shouldBe finalCounts

            And(s"no other line of ${ output.name } should give the final counts")
            output.linesOn(build).count(_ == finalCounts) shouldBe 1
          }
        }
      }

      outputsThatCannotRedraw.foreach { output =>
        Scenario(s"The final counts do not wait for the interval to end: ${ output.name }") {
          withRunningSuite(output, testCount = 2) { (build, worker) =>
            Given(s"Priya is running the tests with progress output alone on ${ output.name }")

            And(s"${ output.name } gained the line `Suites: 0/1. Tests: 2/2: 2 succeeded` ${ output.mostOfInterval } ago")
            succeedNextTests(worker, 2)
            gainCountsLine(build, ago = output.mostOfInterval)

            When("the last module ends")
            val linesGained = output.linesGainedDuring(build)(build.finish())

            Then(s"${ output.name } should gain the line `$finalCounts` at once")
            linesGained shouldBe Seq(finalCounts)
          }
        }
      }

      outputsThatCannotRedraw.foreach { output =>
        Scenario(s"The end does not add a counts line where human-readable output follows: ${ output.name }") {
          withRunningSuite(output, testCount = 2, reporter = "HP") { (build, worker) =>
            Given(s"Priya is running the tests with progress and human-readable output on ${ output.name }")

            And(s"the last counts line of ${ output.name } is `Suites: 0/1. Tests: 2/2: 2 succeeded`")
            succeedNextTests(worker, 2)
            advanceToNextTick(build)

            When("the last module ends before the interval has passed since that line")
            build.finish()

            Then("the human-readable output should follow the last counts line")
            output.linesOn(build).takeWhile(_ != "[core.test]").last shouldBe "Suites: 0/1. Tests: 2/2: 2 succeeded"

            And(s"only the last line of ${ output.name } should be `$finalCounts`")
            output.linesOn(build).indexOf(finalCounts) shouldBe output.linesOn(build).size - 1
          }
        }
      }

      Scenario("The human-readable output takes the place of the progress line") {
        withRunningSuite(liveConsole, testCount = 2, reporter = "HP") { (build, _) =>
          Given("Priya is running the tests with progress and human-readable output on a console that can redraw")
          build.showPromptChanges()

          When("the last module ends")
          build.finish()

          Then("the progress line should be gone")
          build.progressLines shouldBe empty

          And("the console should show the human-readable output")
          liveConsole.linesOn(build) should contain("[core.test]")
        }
      }
    }

    Rule("Progress output ends with counts of zero when no tests run at all") {

      Seq(
        ("progress output alone", "P", console, moduleCannotBeRun),
        ("progress output alone", "P", progressFile, noTestMatches),
        ("progress and human-readable output", "HP", console, noTestMatches),
        ("progress and human-readable output", "HP", progressFile, moduleCannotBeRun),
        ("progress output alone", "P", liveConsole, noTestMatches),
        ("progress and human-readable output", "HP", liveConsole, moduleCannotBeRun)
      ).foreach { (chosen, reporter, output, evaluation) =>
        Scenario(s"Counts of zero end progress output when no tests run at all: $chosen, ${ output.name }, ${ evaluation.reason }") {
          InMemoryBuild.withinTerminal(output.terminal)(evaluation.modules*) { build =>
            Given(s"Priya is running the tests with $chosen on ${ output.name }")
            startEvaluationWithoutTests(build, evaluation, output.arguments(reporter))

            whenScalatestTestEndsWithoutTests(build, evaluation)

            Then(s"the last line of progress output on ${ output.name } should be `$countsOfZero`")
            output.linesOn(build).last shouldBe countsOfZero

            And("no human-readable output should be written")
            // The human-readable output of these modules would end with a line of the same counts.
            output.linesOn(build).count(_ == countsOfZero) shouldBe 1
          }
        }
      }
    }

    Rule("The user chooses where progress output goes") {

      Scenario("The console shows progress and human-readable output by default") {
        InMemoryBuild.within(moduleWithTests(core, testCount = 2)) { build =>
          Given("Priya does not choose any output for the console")

          When("Priya runs the tests")
          val worker = runScalatestTestUntilFirstSuiteStarts(build)
          succeedNextTests(worker, 1)
          advanceToNextTick(build)

          Then("the console should show progress output while the tests run")
          console.linesOn(build) should contain("Suites: 0/1. Tests: 1/2: 1 succeeded")

          And("the console should then show the human-readable output")
          console.linesGainedDuring(build)(build.finish()) should contain("[core.test]")
        }
      }

      Scenario("A filtering character does not change the counts") {
        withRunningSuite(liveConsole, testCount = 2, reporter = "HPc") { (build, worker) =>
          Given("Priya is running the tests with `-oHPc`, which omits succeeded tests")
          givenTheProgressLineShowsNoTestEnded(And, build)
          whenATestSucceeds(worker)
          thenTheSameLineShouldShowOneSuccess(build)
        }
      }

      Scenario("Outputs of every kind can be written by one command") {
        InMemoryBuild.within(moduleWithTests(core, testCount = 1)) { build =>
          Given("Priya is running the only test with an output of each kind")
          val humanReadableFile = os.sub / "tests.txt"
          val jsonFile = os.sub / "report.json"
          val otherFiles = Seq("-fH", humanReadableFile.toString, "-fJ", jsonFile.toString)
          val worker = runScalatestTestUntilFirstSuiteStarts(build, Seq(console, progressFile, terseFile).flatMap(_.arguments("P")) ++ otherFiles*)
          val test = worker.startNextTest()

          And("the test has succeeded")
          worker.succeed(test)

          When("the last module ends")
          build.finish()

          Then(
            """each output should hold its own content:
               |  | output                                 | content                                                           |
               |  | the console, with progress output only | the last line `Suites: 1/1: 1 succeeded. Tests: 1/1: 1 succeeded` |
               |  | a progress file                        | the last line `Suites: 1/1: 1 succeeded. Tests: 1/1: 1 succeeded` |
               |  | a terse file                           | `.`                                                               |
               |  | a file of human-readable output        | a line that names the test                                        |
               |  | a file of JSON output                  | a test that succeeded                                             |""".stripMargin
          )
          Seq(console, progressFile).foreach(_.linesOn(build).last shouldBe "Suites: 1/1: 1 succeeded. Tests: 1/1: 1 succeeded")
          terseFile.linesOn(build) shouldBe Seq(".")
          HumanReadableLines.withoutColourOrIndent(build.linesOf(humanReadableFile)) should contain(s"- ${ test.value }")
          build.jsonRoot(jsonFile).testNode(test.value).outcome shouldBe Some("succeeded")
        }
      }

      Seq(
        ("the console", console, "1 failed"),
        ("a progress file", progressFile, "1 failed"),
        ("a terse file", terseFile, "F")
      ).foreach { (name, output, failure) =>
        Scenario(s"Progress output has no colour where the user turns colour off: $name") {
          // The character `w` turns colour off before the tests start.
          withRunningSuite(output, testCount = 2, reporter = "Pw") { (build, worker) =>
            Given(s"Priya turned colour off for $name")

            When("a test fails")
            worker.fail(worker.startNextTest())

            Then(s"$name should show the failure without colour")
            advanceToNextTick(build)
            output.textOf(build).last should (include(failure) and not include "\u001b")
          }
        }
      }
    }
  }
}
