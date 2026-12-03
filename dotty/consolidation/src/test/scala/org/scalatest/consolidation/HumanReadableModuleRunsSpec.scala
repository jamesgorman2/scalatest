package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.RunOutcome
import org.scalatest.events.TestClassName
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableModuleRunsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private def classes(names: String*): Vector[TestClassName] = names.toVector.map(TestClassName(_))

  private def suiteWithTest(suite: String, test: String = "t"): BuiltNode.Suite = suiteNode(suite)(testNode(test))

  private def runIn(
    worker: Worker,
    suites: Seq[BuiltNode.Suite] = Vector.empty,
    assigned: Vector[TestClassName] = Vector.empty,
    outcome: RunOutcome = RunOutcome.Completed,
    output: Vector[RunOutput] = Vector.empty
  ): AssembledRun =
    assembledRun(assembledEventStream(suites, Some(outcome)), Some(worker), output, assigned)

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

  private final class LibraryCalledDirectly {

    private val output = new HumanReadableLines

    val consolidation: Consolidation = started()

    def addRun(forkGroup: Int, workerIndex: Int, parts: TestRunPart*): EndedRun = consolidation.addRunIn(workerAt(forkGroup, workerIndex), parts*)

    def consolidated(): Vector[String] = {
      consolidation.endInto(output.uncoloured)
      output.linesWithoutSummaryLine
    }
  }

  Feature("Runs in the human-readable output") {

    for (
      (how, endedAs, carriedOutcome, line) <- Vector(
        ("aborted", RunOutcome.Aborted, NodeOutcome.Aborted, "*** RUN ABORTED ***"),
        ("stopped", RunOutcome.Stopped, NodeOutcome.Stopped, "*** RUN STOPPED ***")
      )
    ) {
      Scenario(s"A run that carries an outcome shows its line: a run that carries the outcome $how") {
        Given("the library directly")
        And("run 1, fork group 0, worker index 0: suite Beta runs, run carries no outcome")
        val runOne = runIn(workerAt(0, 0), Vector(suiteWithTest("Beta")), classes("samples.Beta"))
        And(s"run 2, fork group 0, worker index 1: suite Alpha runs, run carries the outcome $how")
        val runTwo = runIn(workerAt(0, 1), Vector(suiteWithTest("Alpha")), classes("samples.Alpha"), endedAs)

        When("the library consolidates them")
        val output = humanReadableOutputOf(rootOfRunsCarrying(None -> runOne, Some(carriedOutcome) -> runTwo))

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
      val library = new LibraryCalledDirectly
      val run = library.addRun(0, 0, runOfSuites("Beta" -> Vector("t"))*)
      run.addAssignedTestClasses(classes("samples.Alpha"))
      run.addAssignedTestClasses(classes("samples.Beta"))

      When("the library consolidates it")
      Then("the run ran one of its assigned test classes, so it does not show its line")
      library.consolidated() shouldBe Vector("[core.test]", "  Beta:", "    - t")
    }

    Scenario("A run that reported a nested suite of an assigned test class ran that class") {
      Given("a run whose suite Outer holds the nested suite samples.Inner, assigned samples.Inner")
      val assignedInner = RunAssembly(module, worker = None).withAssigned(classes("samples.Inner"))

      When("the library consolidates it")
      val lines = outputOfRuns(runAssembledFrom(assignedInner, runStarts, outerHoldingInner, runEndsCompleted)).plainTreeLines

      Then("the run does not show its line")
      lines.map(_.trim) should not contain "Run 1:"
    }

    Scenario("Assigned test classes cannot be added once the consolidation has ended") {
      Given("a run whose consolidation has ended")
      val library = new LibraryCalledDirectly
      val run = library.addRun(0, 0, runOfSuites("Beta" -> Vector("t"))*)
      library.consolidated()

      When("the caller adds the run's assigned test classes")
      Then("the library refuses them")
      an[IllegalStateException] should be thrownBy run.addAssignedTestClasses(classes("samples.Beta"))
    }
  }
}
