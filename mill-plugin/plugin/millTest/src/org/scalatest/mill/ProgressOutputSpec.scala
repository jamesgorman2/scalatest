package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.modules.dependencies.LibraryVersion
import org.scalatest.mill.modules.dependencies.ResolvedDependency
import org.scalatest.mill.output.ProgressOutput
import scala.concurrent.duration.DurationInt
import scala.concurrent.duration.FiniteDuration

final class ProgressOutputSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers {

  private final case class EvaluationWithoutTests(
      chosen: String,
      consoleArgument: String,
      reason: String,
      modules: Seq[InMemoryTestModule],
      testArguments: Seq[String] = Nil
  )(val beforeEnd: InMemoryBuild => Unit)

  private val core: ModuleName = ModuleName("core.test")

  private val app: ModuleName = ModuleName("app.test")

  private val discoveryMessage: String = "Discovering Suites to run..."

  private val finalCounts: String = "Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded"

  private val countsOfZero: String = "Suites: 0/0. Tests: 0/0"

  private val evaluationsWithoutTests: Seq[EvaluationWithoutTests] = Seq(
    EvaluationWithoutTests(
      chosen = "progress output alone",
      consoleArgument = "-oP",
      reason = "a selected module cannot be run",
      modules = Seq(
        moduleWithTests(core, testCount = 1),
        moduleWithTests(app, testCount = 1)
          .copy(scalaTestDependency = ResolvedDependency.pluginScalaTestVersion.copy(version = LibraryVersion("3.2.19")))
      )
    )(beforeEnd = _ => ()),
    EvaluationWithoutTests(
      chosen = "progress and human-readable output",
      consoleArgument = "-oHP",
      reason = "no test in any module matches",
      modules = Seq(moduleWithTests(core, testCount = 0), moduleWithTests(app, testCount = 0)),
      testArguments = Seq("--", "-n", "samples.Slow")
    ) { build =>
      build.runChecks()
      build.startFirstTestClass(core)
      advanceToNextTick(build)
    }
  )

  private def moduleWithTests(name: ModuleName, testCount: Int): InMemoryTestModule = {
    val tests = (1 to testCount).map(number => TestName(s"test $number"))
    InMemoryTestModule(name, forkGroups = Seq(Seq(InMemoryTestClass(TestClassName("samples.LedgerSpec"), tests))))
  }

  /** Runs `scalatest/test` on one module, whose only suite has started. */
  private def withRunningSuite(testCount: Int, consoleArgument: String = "-oP")(test: (InMemoryBuild, InMemoryTestWorker) => Unit): Unit =
    InMemoryBuild.within(moduleWithTests(core, testCount)) { build =>
      test(build, startSuite(build, consoleArgument))
    }

  /** Runs `scalatest/test` on the module `core.test` until its first suite has started. */
  private def startSuite(build: InMemoryBuild, arguments: String*): InMemoryTestWorker = {
    build.startScalatestTest(core.value +: arguments*)
    build.runChecks()
    build.startFirstTestClass(core)
  }

  private def succeedNextTests(worker: InMemoryTestWorker, count: Int): Unit = (1 to count).foreach(_ => worker.succeed(worker.startNextTest()))

  private def linesOn(build: InMemoryBuild): Seq[String] = HumanReadableLines.withoutColourOrIndent(build.stdoutLines)

  private def advanceToNextTick(build: InMemoryBuild): Unit = build.tickScheduler.advance(ProgressOutput.shortestGap)

  private def linesGainedDuring(build: InMemoryBuild)(step: => Unit): Seq[String] = {
    val earlierLines = linesOn(build)
    step
    linesOn(build).drop(earlierLines.size)
  }

  /** The console gains a line with the latest counts at the next tick, and then `ago` passes. */
  private def gainCountsLine(build: InMemoryBuild, ago: FiniteDuration): Unit = {
    advanceToNextTick(build)
    build.tickScheduler.advance(ago)
  }

  Feature("Progress output") {

    Rule("An output that cannot redraw gains a line when the counts change, at most once in each interval") {

      Scenario("A change after the interval adds a line at once: a console that cannot redraw") {
        withRunningSuite(testCount = 9) { (build, worker) =>
          Given("a console that cannot redraw gained the line `Suites: 0/1. Tests: 1/9: 1 succeeded` 10 seconds ago")
          succeedNextTests(worker, 1)
          gainCountsLine(build, ago = 10.seconds)
          val earlierLines = linesOn(build)

          When("a test succeeds")
          succeedNextTests(worker, 1)

          Then("a console that cannot redraw should gain the line `Suites: 0/1. Tests: 2/9: 2 succeeded` at once")
          linesGainedDuring(build)(advanceToNextTick(build)) shouldBe Seq("Suites: 0/1. Tests: 2/9: 2 succeeded")

          And("the earlier lines of a console that cannot redraw should be unchanged")
          linesOn(build).take(earlierLines.size) shouldBe earlierLines
        }
      }

      Scenario("A change within the interval waits for the interval to end: a console that cannot redraw") {
        withRunningSuite(testCount = 9) { (build, worker) =>
          Given("the last counts line of a console that cannot redraw was written 9 seconds ago")
          gainCountsLine(build, ago = 9.seconds)

          When("a test succeeds")
          succeedNextTests(worker, 1)

          Then("a console that cannot redraw should not gain a line until 10 seconds after that line")
          linesGainedDuring(build)(build.tickScheduler.advance(900.millis)) shouldBe empty
          linesGainedDuring(build)(build.tickScheduler.advance(100.millis)) should have size 1
        }
      }

      Scenario("Several changes within one interval add one line with the latest counts: a console that cannot redraw") {
        withRunningSuite(testCount = 9) { (build, worker) =>
          Given("the last line of a console that cannot redraw is `Suites: 0/1. Tests: 1/9: 1 succeeded`")
          succeedNextTests(worker, 1)
          advanceToNextTick(build)

          val linesGained = linesGainedDuring(build) {
            And("3 more tests have succeeded since that line")
            (1 to 3).foreach { _ =>
              build.tickScheduler.advance(1.second)
              succeedNextTests(worker, 1)
            }

            When("10 seconds has passed since that line")
            build.tickScheduler.advance(7.seconds)
          }

          Then("a console that cannot redraw should gain only the line `Suites: 0/1. Tests: 4/9: 4 succeeded`")
          linesGained shouldBe Seq("Suites: 0/1. Tests: 4/9: 4 succeeded")
        }
      }

      Scenario("Unchanged counts do not add a line: a console that cannot redraw") {
        withRunningSuite(testCount = 9) { (build, _) =>
          Given("the last line of a console that cannot redraw shows the latest counts")
          advanceToNextTick(build)

          When("10 seconds has passed since that line")
          val linesGained = linesGainedDuring(build)(build.tickScheduler.advance(10.seconds))

          Then("a console that cannot redraw should not gain a line")
          linesGained shouldBe empty
        }
      }
    }

    Rule("Progress output says that suites are being discovered until the first module's test classes are known") {

      Scenario("Progress output starts with the discovery message: a console that cannot redraw") {
        InMemoryBuild.within(moduleWithTests(core, testCount = 1), moduleWithTests(app, testCount = 1)) { build =>
          // Nothing to do: a module's test classes become known only when the test runs the task of its tests.
          Given("the test classes of every selected module are unknown")

          When("Priya runs the tests with progress output on a console that cannot redraw")
          build.startScalatestTest(core.value, app.value, "-oP")

          Then(s"a console that cannot redraw should show `$discoveryMessage`")
          linesOn(build) should contain(discoveryMessage)
        }
      }

      Scenario("The first counts follow the discovery message without waiting for the interval to end: a console that cannot redraw") {
        val twelveTestClasses = (1 to 12).map(number => InMemoryTestClass.withOneTest(TestClassName(s"samples.Suite$number")))
        InMemoryBuild.within(InMemoryTestModule(core, forkGroups = Seq(twelveTestClasses)), moduleWithTests(app, testCount = 1)) { build =>
          Given(s"a console that cannot redraw gained the line `$discoveryMessage` 9 seconds ago")
          build.startScalatestTest(core.value, app.value, "-oP")
          build.runChecks()
          build.tickScheduler.advance(9.seconds)

          When("the 12 test classes of the first of 2 modules become known")
          build.launchTestWorkers(core)

          Then("a console that cannot redraw should gain the line `Suites: 0/12+. Tests: 0/0+` at once")
          linesGainedDuring(build)(advanceToNextTick(build)) shouldBe Seq("Suites: 0/12+. Tests: 0/0+")
        }
      }
    }

    Rule("The end of the last module adds a counts line only where no human-readable output follows") {

      Scenario("Progress output alone ends with the final counts: a console that cannot redraw") {
        withRunningSuite(testCount = 2) { (build, worker) =>
          Given("Priya is running the tests with progress output alone on a console that cannot redraw")

          And("both tests of the only suite have succeeded")
          succeedNextTests(worker, 2)

          When("the last module ends")
          // The counts are final once the suite has ended, so a counts line can give them before the module ends.
          worker.finishTestClass()
          advanceToNextTick(build)
          build.finish()

          Then(s"the last line of a console that cannot redraw should be `$finalCounts`")
          linesOn(build).last shouldBe finalCounts

          And("no other line of a console that cannot redraw should give the final counts")
          linesOn(build).count(_ == finalCounts) shouldBe 1
        }
      }

      Scenario("The final counts do not wait for the interval to end: a console that cannot redraw") {
        withRunningSuite(testCount = 2) { (build, worker) =>
          Given("Priya is running the tests with progress output alone on a console that cannot redraw")

          And("a console that cannot redraw gained the line `Suites: 0/1. Tests: 2/2: 2 succeeded` 9 seconds ago")
          succeedNextTests(worker, 2)
          gainCountsLine(build, ago = 9.seconds)

          When("the last module ends")
          val linesGained = linesGainedDuring(build)(build.finish())

          Then(s"a console that cannot redraw should gain the line `$finalCounts` at once")
          linesGained shouldBe Seq(finalCounts)
        }
      }

      Scenario("The end does not add a counts line where human-readable output follows: a console that cannot redraw") {
        withRunningSuite(testCount = 2, consoleArgument = "-oHP") { (build, worker) =>
          Given("Priya is running the tests with progress and human-readable output on a console that cannot redraw")

          And("the last counts line of a console that cannot redraw is `Suites: 0/1. Tests: 2/2: 2 succeeded`")
          succeedNextTests(worker, 2)
          advanceToNextTick(build)

          When("the last module ends before the interval has passed since that line")
          build.finish()

          Then("the human-readable output should follow the last counts line")
          linesOn(build).takeWhile(_ != "[core.test]").last shouldBe "Suites: 0/1. Tests: 2/2: 2 succeeded"

          And(s"only the last line of a console that cannot redraw should be `$finalCounts`")
          linesOn(build).indexOf(finalCounts) shouldBe linesOn(build).size - 1
        }
      }
    }

    Rule("Progress output ends with counts of zero when no tests run at all") {

      evaluationsWithoutTests.foreach { evaluation =>
        Scenario(
          s"Counts of zero end progress output when no tests run at all: ${ evaluation.chosen }, a console that cannot redraw, ${ evaluation.reason }"
        ) {
          InMemoryBuild.within(evaluation.modules*) { build =>
            Given(s"Priya is running the tests with ${ evaluation.chosen } on a console that cannot redraw")
            build.startScalatestTest(Seq(core.value, app.value, evaluation.consoleArgument) ++ evaluation.testArguments*)

            When(s"`scalatest/test` ends because ${ evaluation.reason }")
            evaluation.beforeEnd(build)
            build.finish()

            Then(s"the last line of progress output on a console that cannot redraw should be `$countsOfZero`")
            linesOn(build).last shouldBe countsOfZero

            And("no human-readable output should be written")
            // The human-readable output of these modules would end with a line of the same counts.
            linesOn(build).count(_ == countsOfZero) shouldBe 1
          }
        }
      }
    }

    Rule("The user chooses where progress output goes") {

      Scenario("The console shows progress and human-readable output by default") {
        InMemoryBuild.within(moduleWithTests(core, testCount = 2)) { build =>
          // Nothing to do: `startSuite` below is not given an `-o`.
          Given("Priya does not choose any output for the console")

          When("Priya runs the tests")
          val worker = startSuite(build)
          succeedNextTests(worker, 1)
          advanceToNextTick(build)

          Then("the console should show progress output while the tests run")
          linesOn(build) should contain("Suites: 0/1. Tests: 1/2: 1 succeeded")

          And("the console should then show the human-readable output")
          linesGainedDuring(build)(build.finish()) should contain("[core.test]")
        }
      }

      Scenario("Progress output has no colour where the user turns colour off: the console") {
        // `-oPw` turns colour off before the tests start.
        withRunningSuite(testCount = 2, consoleArgument = "-oPw") { (build, worker) =>
          Given("Priya turned colour off for the console")

          When("a test fails")
          worker.fail(worker.startNextTest())

          Then("the console should show the failure without colour")
          advanceToNextTick(build)
          build.stdoutLines.last should (include("1 failed") and not include "\u001b")
        }
      }
    }
  }
}
