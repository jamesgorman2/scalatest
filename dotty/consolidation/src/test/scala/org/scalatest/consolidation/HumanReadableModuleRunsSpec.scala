package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.RunOutcome
import org.scalatest.events.TestClassName
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableModuleRunsSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with ConsolidatedRuns {

  private def classes(names: String*): Vector[TestClassName] = names.toVector.map(TestClassName(_))

  private def suiteWithTest(suite: String, test: String = "t"): BuiltNode.Suite = suiteNode(suite)(testNode(test))

  private def runIn(
    worker: Worker,
    suites: Seq[BuiltNode.Suite] = Vector.empty,
    assigned: Vector[TestClassName] = Vector.empty,
    endedAs: RunOutcome = RunOutcome.Completed,
    output: Vector[CapturedIO] = Vector.empty
  ): BuiltRun =
    builtRun(suites, ending = Some(endedAs), output = output, worker = Some(worker), assigned = assigned)

  private val outerHoldingInner: TestRunPart = TestRunPart.Events(
    """
    structure
      suite "Outer", class "samples.Outer"
        suite "Inner", class "samples.Inner"
          test "t", label "- t"
    suite "Outer": SuiteStarting
    suite "Inner": SuiteStarting
    test "t": TestStarting
    test "t": TestSucceeded
    suite "Inner": SuiteCompleted
    suite "Outer": SuiteCompleted
    """
  )

  private val wrapperOfLedgerSuiteCompletes: TestRunPart = TestRunPart.Events(
    """
    structure
      suite "RetryingSuite", class "samples.RetryingSuite", test class "samples.LedgerSuite"
        test "opens", label "- opens"
    suite "RetryingSuite": SuiteStarting
    test "opens": TestStarting
    test "opens": TestSucceeded
    suite "RetryingSuite": SuiteCompleted
    """
  )

  Feature("Runs in the human-readable output") {

    for (
      (outcomeName, endedAs, line) <- Vector(
        ("aborted", RunOutcome.Aborted, "*** RUN ABORTED ***"),
        ("stopped", RunOutcome.Stopped, "*** RUN STOPPED ***")
      )
    ) {
      Scenario(s"A run that has an outcome shows its line: a run that has the outcome $outcomeName") {
        val runs = DataTable.of("run", "suite", "outcome")(Vector("1", "Beta", "none"), Vector("2", "Alpha", outcomeName))
        Given(s"the module `core.test` has these runs:\n$runs")
        val runOne = runIn(workerAt(0, 0), Vector(suiteWithTest("Beta")), classes("samples.Beta"))
        val runTwo = runIn(workerAt(0, 1), Vector(suiteWithTest("Alpha")), classes("samples.Alpha"), endedAs)

        When("the library consolidates them")
        val output = outputOfRuns(runOne, runTwo)

        Then(s"Beta sits under the module's line, then run 2's line holds Alpha and $line")
        output.plainTree shouldBe
          s"""[core.test]
            |  Beta:
            |    - t
            |  Run 2:
            |    Alpha:
            |      - t
            |    $line""".stripExpectedMargin
      }
    }

    Scenario("A run that has a failure attached shows its line, its abort, then each failure") {
      Given("run 1 of the module `core.test`, of suite Beta, completed")
      val runOne = runIn(workerAt(0, 0), Vector(suiteWithTest("Beta")))
      And("run 2, of suite Alpha, completed, and has two failures attached, the first of two lines")
      val runTwo = runIn(workerAt(0, 1), Vector(suiteWithTest("Alpha"))).copy(failures = Vector("first failure\nits second line", "second failure"))

      When("the library consolidates them")
      val output = outputOfRuns(runOne, runTwo)

      Then("run 2's line holds Alpha, then `*** RUN ABORTED ***`, with each failure's lines one level deeper, in the order attached")
      output.plainTree shouldBe
        """[core.test]
          |  Beta:
          |    - t
          |  Run 2:
          |    Alpha:
          |      - t
          |    *** RUN ABORTED ***
          |      first failure
          |      its second line
          |      second failure""".stripExpectedMargin
      And("the lines of the abort and of the failures are red")
      output.unindentedTreeLines should contain allOf (
        "{red}*** RUN ABORTED ***{reset}",
        "{red}first failure{reset}",
        "{red}its second line{reset}",
        "{red}second failure{reset}"
      )
    }

    for (
      (ending, run, reportedLines) <- Vector(
        (
          "aborted with a message",
          builtRun(closing = Vector(runEventWritten("""RunAborted(message: "out of memory")""")), ending = Some(RunOutcome.Aborted)),
          Vector("    *** RUN ABORTED ***", "      out of memory")
        ),
        ("stopped", builtRun(ending = Some(RunOutcome.Stopped)), Vector("    *** RUN STOPPED ***"))
      )
    ) {
      Scenario(s"A run's failures follow what the run reported: a run that $ending") {
        Given(s"a run of the module `core.test` reported that it $ending, and has a failure attached")
        val runWithFailure = run.copy(failures = Vector("claim log unreadable"))

        When("the library consolidates it")
        val lines = outputOfRuns(runWithFailure).plainTreeLines

        Then("the failure comes last, one level deeper than the line that says how the run ended")
        lines shouldBe Vector("[core.test]", "  Run 1:") ++ reportedLines :+ "      claim log unreadable"
      }
    }

    Scenario("A run assigned test classes that ran none of them shows its line; a run assigned none that ran none does not show its line: assigned classes that did not run") {
      Given("the library directly")
      And("run 1, fork group 0, worker index 0: suite Beta runs, run ended completed")
      val runOne = runIn(workerAt(0, 0), Vector(suiteWithTest("Beta")), classes("samples.Beta"))
      And("run 2, fork group 0, worker index 1: run ended completed, with assigned classes samples.Alpha")
      val runTwo = runIn(workerAt(0, 1), assigned = classes("samples.Alpha"))
      And("run 3, fork group 0, worker index 2: run ended completed, with no assigned class")
      val runThree = runIn(workerAt(0, 2))

      When("the library consolidates them")
      val lines = outputOfRuns(runOne, runTwo, runThree).plainTreeLines

      Then("the output holds the line `  Run 2:` and no line `  Run 1:` or `  Run 3:`")
      lines should contain("  Run 2:")
      lines should contain noneOf ("  Run 1:", "  Run 3:")

      And("the line `  Beta:` sits directly under `[core.test]`")
      lines.take(2) shouldBe Vector("[core.test]", "  Beta:")
    }

    Scenario("The suites of runs that are not shown form one list by name, which lists a suite once for each run it ran in; shown runs follow that list in order of number: three hidden runs and two shown") {
      Given("the library directly")
      val runOne = runIn(workerAt(0, 0), Vector(suiteWithTest("Zeta"), suiteWithTest("Alpha")), classes("samples.Zeta", "samples.Alpha"))
      val runTwo = runIn(workerAt(0, 1), Vector(suiteWithTest("Mid")), classes("samples.Mid"), output = Vector(stdout("two")))
      val runThree = runIn(workerAt(1, 0), Vector(suiteWithTest("Alpha", test = "u"), suiteWithTest("Beta")), classes("samples.Alpha", "samples.Beta"))
      val runTen = runIn(workerAt(1, 7), Vector(suiteWithTest("Kilo"), suiteWithTest("Last")), classes("samples.Last", "samples.Kilo"), output = Vector(stdout("ten")))
      val emptyRuns = (6 to 1 by -1).map(workerIndex => runIn(workerAt(1, workerIndex)))

      And("the runs are given to the library in the order 10, 3, 9, 8, 7, 6, 5, 4, 2, 1, so run 3's Alpha starts before run 1's")
      val runsInOrderGiven = Vector(runTen, runThree) ++ emptyRuns ++ Vector(runTwo, runOne)

      When("the library consolidates them")
      val output = outputOfRuns(runsInOrderGiven*)

      Then("the hidden runs' suites come first, sorted by name with run 1's Alpha before run 3's, then the lines of runs 2 and 10")
      output.plainTree shouldBe
        """[core.test]
          |  Alpha:
          |    - t
          |  Alpha:
          |    - u
          |  Beta:
          |    - t
          |  Zeta:
          |    - t
          |  Run 2:
          |    Mid:
          |      - t
          |    [stdout] two
          |  Run 10:
          |    Kilo:
          |      - t
          |    Last:
          |      - t
          |    [stdout] ten""".stripExpectedMargin
    }

    Scenario("A completed run whose only test class ran in a wrapper suite does not show its line") {
      val samples = ModuleName("samples")
      val consolidation = started()
      consolidation.addRun(samples) { run =>
        Given("a run of `samples` was assigned only `LedgerSuite`, which has the annotation `@WrapWith`")
        run.addAssigned(classes("samples.LedgerSuite"))
        And("the run completed the wrapper suite of `LedgerSuite`, `RetryingSuite`")
        run.addAll(runStarts, wrapperOfLedgerSuiteCompletes, runEndsCompleted)
      }

      When("the consolidation writes the human-readable output")
      val lines = humanReadableOutputOf(consolidation.state).plainTreeLines

      Then("the human-readable output should show `RetryingSuite` directly under `samples`")
      lines.take(2) shouldBe Vector("[samples]", "  RetryingSuite:")
      But("the human-readable output should not show the line of the run")
      lines.map(_.trim) should not contain "Run 1:"
    }

    Scenario("A run that ended before it reported a suite is shown with the test class that it started on") {
      val consolidation = started()
      consolidation.addRun(ModuleName("samples")) { run =>
        Given("a run of `samples` started on `LedgerSuite`, without reporting a suite of it")
        run.addAll(runStarts, TestRunPart.Events("""test class "samples.LedgerSuite" starting"""))
        And("the process of the run died")
        run.workerEnded(result = None)
      }

      When("the consolidation writes the human-readable output")
      val runTree = humanReadableOutputOf(consolidation.state).plainSubtreeAt("Run 1:")

      Then("the human-readable output should show the run as aborted")
      runTree should include("*** RUN ABORTED ***")
      And("the human-readable output should show `LedgerSuite` inside the run as aborted")
      runTree should include("samples.LedgerSuite *** ABORTED ***")
    }
  }

  Feature("Modules in which no tests matched") {

    Scenario("A module in which no tests matched is left out, with its captured output") {
      Given("a run of suite Beta in the module `core.test`")
      val consolidation = started()
      consolidation.addRun(module)(_.addAll(runOfSuites("Beta" -> Vector("t"))*))
      And("the module `api.test`, in which no tests matched, has a stdout line attached")
      val api = consolidation.module(ModuleName("api.test"))
      api.add(stdout("loading samples.Noisy"))
      api.noTestsMatched()
      api.end()

      When("the library consolidates them")
      val lines = humanReadableOutputOf(consolidation.state).plainTreeLines

      Then("the output shows only `core.test`")
      lines shouldBe Vector("[core.test]", "  Beta:", "    - t")
    }

    Scenario("The runs of a module in which no tests matched are left out, and the summary line does not count their suites") {
      Given("a run of suite Beta in the module `core.test`")
      val consolidation = started()
      consolidation.addRun(module)(_.addAll(runOfSuites("Beta" -> Vector("t"))*))
      And("the module `api.test`, in which no tests matched, has a run of suite Alpha that ran no test")
      val api = ModuleName("api.test")
      consolidation.addRun(api)(_.addAll(runOfSuites("Alpha" -> Vector.empty)*))
      consolidation.module(api).noTestsMatched()

      When("the library consolidates them")
      Vector(module, api).foreach(consolidation.module(_).end())
      val output = humanReadableOutputOf(consolidation.endInto())

      Then("the output shows only `core.test`")
      output.plainTreeLines shouldBe Vector("[core.test]", "  Beta:", "    - t")
      And("its summary line counts only Beta")
      output.summaryLineParts.suites shouldBe CountedNodes("1/1", Vector("1 succeeded"))
    }
  }

  Feature("Assigned test classes") {

    Scenario("A run that ran one of its assigned test classes and not another does not show its line") {
      Given("a run of suite Beta, assigned samples.Beta and samples.Alpha")
      val run = runIn(workerAt(0, 0), Vector(suiteWithTest("Beta")), classes("samples.Beta", "samples.Alpha"))

      When("the library consolidates it")
      val lines = outputOfRuns(run).plainTreeLines

      Then("Beta sits directly under the module's line")
      lines.take(2) shouldBe Vector("[core.test]", "  Beta:")
    }

    Scenario("A run that ran nothing and was never given assigned test classes does not show its line") {
      Given("a run that ran nothing and was given no assigned test classes")
      val run = runIn(workerAt(0, 0))

      When("the library consolidates it")
      val lines = outputOfRuns(run).plainTreeLines

      Then("the output holds only the module's line")
      lines shouldBe Vector("[core.test]")
    }

    Scenario("A run's assigned test classes accumulate across calls") {
      Given("a run of suite Beta, given assigned test class samples.Alpha and then samples.Beta")
      val consolidation = started()
      consolidation.addRun(module, Some(workerAt(0, 0))) { run =>
        run.addAll(runOfSuites("Beta" -> Vector("t"))*)
        run.addAssigned(classes("samples.Alpha"))
        run.addAssigned(classes("samples.Beta"))
      }

      When("the library consolidates it")
      val lines = humanReadableOutputOf(consolidation.state).plainTreeLines

      Then("the run ran one of its assigned test classes, so it does not show its line")
      lines shouldBe Vector("[core.test]", "  Beta:", "    - t")
    }

    Scenario("A run that reported a nested suite of an assigned test class ran that class") {
      Given("a run whose suite Outer holds the nested suite samples.Inner, assigned samples.Inner")
      val consolidation = started()
      consolidation.addRun(module) { run =>
        run.addAll(runStarts, outerHoldingInner, runEndsCompleted)
        run.addAssigned(classes("samples.Inner"))
      }

      When("the library consolidates it")
      val lines = humanReadableOutputOf(consolidation.state).plainTreeLines

      Then("the run does not show its line")
      lines.map(_.trim) should not contain "Run 1:"
    }
  }
}
