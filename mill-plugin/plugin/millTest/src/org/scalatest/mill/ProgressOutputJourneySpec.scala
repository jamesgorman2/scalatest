package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.output.ProgressOutput

final class ProgressOutputJourneySpec extends AnyFreeSpec with JourneyKeywords with should.Matchers {

  private val core: ModuleName = ModuleName("core.test")

  private val app: ModuleName = ModuleName("app.test")

  private def progressLineShouldShow(line: String, counts: String, build: InMemoryBuild): Unit = {
    Step(s"The $line should show `$counts`")
    build.advance(ProgressOutput.shortestGap)
    build.progressLines shouldBe Seq(counts)
  }

  "A developer watches the tests at a terminal" in {
    Goal("Priya, a developer, sees how far the tests have got, and how many have failed so far, before the last of them ends.")

    Step("Priya's build has the test modules `core.test` and `app.test`")
    Step("`core.test` has the test classes `CalculatorSuite`, with 3 tests, and `StackSuite`, with 2 tests")
    val calculatorSuite = InMemoryTestClass.withNumberedTests(TestClassName("CalculatorSuite"), testCount = 3)
    val stackSuite = InMemoryTestClass.withNumberedTests(TestClassName("StackSuite"), testCount = 2)
    val coreTest = InMemoryTestModule(core, forkGroups = Seq(Seq(calculatorSuite, stackSuite)))

    Step("`app.test` has the test class `OrderSuite`, with 1 test")
    val orderSuite = InMemoryTestClass.withNumberedTests(TestClassName("OrderSuite"), testCount = 1)
    val appTest = InMemoryTestModule(app, forkGroups = Seq(Seq(orderSuite)))

    InMemoryBuild.withinTerminal(Terminal.live)(coreTest, appTest) { build =>
      Step("Priya runs `scalatest/test` on both modules, on a console that can redraw")
      build.startScalatestTest(core.value, app.value)
      build.runChecks()

      Step("The test classes of `core.test` become known before those of `app.test`")
      val coreWorker = build.launchTestWorkers(core).head

      Step("`CalculatorSuite` starts")
      coreWorker.start()
      coreWorker.startNextTestClass()
      build.showPromptChanges()

      progressLineShouldShow("progress line", "Suites: 0/2+. Tests: 0/3+", build)

      Step("A test of `CalculatorSuite` succeeds")
      coreWorker.succeed(coreWorker.startNextTest())

      Step("The test classes of `app.test` become known")
      val appWorker = build.launchTestWorkers(app).head

      progressLineShouldShow("same line", "Suites: 0/3. Tests: 1/3+: 1 succeeded", build)

      Step("A second test of `CalculatorSuite` succeeds")
      coreWorker.succeed(coreWorker.startNextTest())

      Step("The third test of `CalculatorSuite` fails")
      coreWorker.fail(coreWorker.startNextTest())

      Step("`CalculatorSuite` ends")
      coreWorker.finishTestClass()

      progressLineShouldShow("same line", "Suites: 1/3: 1 failed. Tests: 3/3+: 2 succeeded, 1 failed", build)

      Step("`StackSuite` and `OrderSuite` start")
      coreWorker.startNextTestClass()
      appWorker.start()
      appWorker.startNextTestClass()

      progressLineShouldShow("same line", "Suites: 1/3: 1 failed. Tests: 3/6: 2 succeeded, 1 failed", build)

      Step("The remaining tests succeed")
      Step("The last module ends")
      val run = build.finish()

      Step("The progress line should be gone")
      build.progressLines shouldBe empty

      Step("The human-readable output should end with `Suites: 3/3: 2 succeeded, 1 failed. Tests: 6/6: 5 succeeded, 1 failed`")
      run.stdoutWithoutColourOrIndent.last shouldBe "Suites: 3/3: 2 succeeded, 1 failed. Tests: 6/6: 5 succeeded, 1 failed"
    }
  }
}
