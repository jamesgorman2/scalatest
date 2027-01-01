package org.scalatest.consolidation

import org.scalatest.consolidation.testresults.state.Attachments
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.events.RunOutcome
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class TerseResultsSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  extension (results: TerseResults) {

    private def charactersNewIn(state: ConsolidatedTestResultState): String = results.newIn(state).map(_.text).mkString
  }

  private def charactersOf(state: ConsolidatedTestResultState): String = new TerseResults().charactersNewIn(state)

  private val calculatorRunWithIgnoredTest: BuiltRun = runHolding(suiteNode("CalculatorSuite")(testNode("divides", BuiltExecution.ignored)))

  private val calculatorRunWhereAddsSucceeded: BuiltRun = runHolding(suiteNode("CalculatorSuite")(testNode("adds", BuiltExecution.succeeded)))

  private def failedAt(millis: Long): BuiltExecution = endedByFailure("TestFailed").closedAt(millis)

  private def succeededAt(millis: Long): BuiltExecution = BuiltExecution.succeeded.closedAt(millis)

  "Terse results" when {

    "an ignored test has no event" should {

      "give its character only once its module has ended" in {
        val consolidation = started()
        val coreModule = consolidation.module(core)
        calculatorRunWithIgnoredTest.addedTo(coreModule)
        val results = new TerseResults
        val whileModuleIsOpen = results.charactersNewIn(consolidation.state)
        coreModule.end()
        (whileModuleIsOpen, results.charactersNewIn(consolidation.state)) shouldBe (("", "I"))
      }

      "not give its character if no test of its module matched" in {
        val consolidation = started()
        val coreModule = consolidation.module(core)
        calculatorRunWithIgnoredTest.addedTo(coreModule)
        coreModule.noTestsMatched()
        coreModule.end()
        charactersOf(consolidation.state) shouldBe ""
      }
    }

    "a test runs twice in one run" should {
      "give a character as each execution ends" in {
        val events = runEventsOf(
          eventLogOfStartedSuite("CalculatorSuite", addsTest),
          """test "adds": TestStarting
            |test "adds": TestSucceeded
            |test "adds" execution 2: TestStarting
            |test "adds" execution 2: TestSucceeded"""
        )
        val consolidation = started()
        val run = consolidation.module(core).addRun(None)
        val results = new TerseResults
        events.dropRight(2).foreach(run.add)
        val afterFirstExecution = results.charactersNewIn(consolidation.state)
        events.takeRight(2).foreach(run.add)
        (afterFirstExecution, results.charactersNewIn(consolidation.state)) shouldBe ((".", "."))
      }
    }

    "a test runs again in a second run of its module" should {
      "give a character for each run" in {
        val consolidation = started()
        val results = new TerseResults
        calculatorRunWhereAddsSucceeded.addedTo(consolidation.module(core))
        val afterFirstRun = results.charactersNewIn(consolidation.state)
        calculatorRunWhereAddsSucceeded.addedTo(consolidation.module(core))
        (afterFirstRun, results.charactersNewIn(consolidation.state)) shouldBe ((".", "."))
      }
    }

    "the first execution of a test ends after the second" should {
      "place the character of the first execution by its own end time" in {
        val events = runEventsOf(
          eventLogOfStartedSuite("CalculatorSuite", s"$addsTest\n$popsTest"),
          """test "adds" execution 1: TestStarting
            |test "adds" execution 2: TestStarting
            |test "adds" execution 2: TestSucceeded(timeStamp: 10)
            |test "pops": TestStarting
            |test "pops": TestFailed(message: "2 did not equal 3", timeStamp: 20)
            |test "adds" execution 1: TestSucceeded(timeStamp: 30)"""
        )
        val consolidation = started()
        val run = consolidation.module(core).addRun(None)
        val results = new TerseResults
        events.dropRight(3).foreach(run.add)
        results.newIn(consolidation.state)
        events.takeRight(3).foreach(run.add)
        results.charactersNewIn(consolidation.state) shouldBe "F."
      }
    }

    "a test has the same path in two modules whose runs have equal workers" should {
      "give a character for each module" in {
        val run = calculatorRunWhereAddsSucceeded.copy(worker = Some(workerAt(0, 0)))
        charactersOf(consolidationOf(Vector(builtModule(Vector(run), name = api), builtModule(Vector(run), name = core)))) shouldBe ".."
      }
    }

    "a run is added before a run that has already closed" should {
      "give only the characters of the added run" in {
        val consolidation = started()
        val results = new TerseResults
        calculatorRunWhereAddsSucceeded.copy(worker = Some(workerAt(0, 1))).addedTo(consolidation.module(core))
        results.newIn(consolidation.state)
        runHolding(suiteNode("StackSuite")(testNode("pops", endedByFailure("TestFailed"))))
          .copy(worker = Some(workerAt(0, 0)))
          .addedTo(consolidation.module(core))
        results.charactersNewIn(consolidation.state) shouldBe "F"
      }
    }

    "a run was closed in an earlier state and its module is still open" should {
      // The library never changes the suites of a closed run. The change here shows that the run is not walked again.
      "not look for results in the run again" in {
        val results = new TerseResults
        results.newIn(stateOfRuns(calculatorRunWhereAddsSucceeded))
        val changedRun = runHolding(suiteNode("StackSuite")(testNode("pops", BuiltExecution.succeeded)))
        results.charactersNewIn(stateOfRuns(changedRun)) shouldBe ""
      }
    }

    "a run reports that it aborted while a suite is open" should {
      "give no character until the run has ended, and then the suite's before the run's" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, eventLogOfStartedSuite("CalculatorSuite", addsTest), """run: RunAborted(message: "out of memory")""")
        val results = new TerseResults
        val whileRunIsOpen = results.charactersNewIn(consolidation.state)
        run.end()
        (whileRunIsOpen, results.charactersNewIn(consolidation.state)) shouldBe (("", "AR"))
      }
    }

    "a module ends while its run and a suite are open" should {
      "give the characters of the suite and the run" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, eventLogOfStartedSuite("CalculatorSuite", addsTest))
        consolidation.module(core).end()
        charactersOf(consolidation.state) shouldBe "AR"
      }
    }

    "the consolidation ends while a module and its run are open" should {
      "give the characters of the run, its ignored test that has no event, and the module" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, eventLogOfSuite("CalculatorSuite", s"$addsTest, ignored"))
        consolidation.end()
        charactersOf(consolidation.state) shouldBe "RIM"
      }
    }

    "a module was closed in an earlier state" should {
      "give no character for the module again" in {
        val suite = suiteNode("CalculatorSuite")(testNode("adds", BuiltExecution.succeeded), testNode("divides", BuiltExecution.ignored))
        val failedModule = builtModule(
          Vector(runHolding(suite)),
          attachments = Attachments(Vector("the module failed"), Vector.empty),
          endedAt = Some(0L)
        )
        val state = consolidationOf(Vector(failedModule))
        val results = new TerseResults
        results.newIn(state)
        results.charactersNewIn(state) shouldBe ""
      }
    }

    "a run ends before it builds a suite from a test class that it started on" should {
      "give a character for the test class and one for the run" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, """test class "samples.CalculatorSuite" starting""").end()
        charactersOf(consolidation.state) shouldBe "AR"
      }
    }

    "a suite, a scope and a test are open when their run ends" should {
      "give characters only for the suite and the run" in {
        val openTest = testNode("adds", BuiltExecution.unclosed)
        val suite = suiteNode("CalculatorSuite", BuiltExecution.unclosed)(scopeNode("A calculator", BuiltExecution.unclosed)(openTest))
        charactersOf(stateOfRunHolding(suite)) shouldBe "AR"
      }
    }

    "a suite completes without starting its nested suite" should {
      "give no character for the nested suite" in {
        charactersOf(stateOfRunHolding(suiteNode("LedgerSuite")(suiteNode("AuditSuite", BuiltExecution.notRun)()))) shouldBe ""
      }
    }

    "a run stopped" should {
      "give no character for the run" in {
        charactersOf(stateOfRuns(runEndedAs(RunOutcome.Stopped)())) shouldBe ""
      }
    }

    "several results are new in one state" should {

      "give those with an end time in the order of that time, across modules" in {
        val apiModule = builtModule(Vector(runHolding(suiteNode("ApiSuite")(testNode("answers", failedAt(20L))))), name = api)
        val coreModule = builtModule(Vector(runHolding(suiteNode("CoreSuite")(testNode("adds", succeededAt(10L))))), name = core)
        charactersOf(consolidationOf(Vector(apiModule, coreModule))) shouldBe ".F"
      }

      "give those with the same end time in the order of the tree" in {
        val suite = suiteNode("CalculatorSuite")(testNode("adds", failedAt(10L)), testNode("pops", succeededAt(10L)))
        charactersOf(stateOfRunHolding(suite)) shouldBe "F."
      }

      "give those with an end time before those without one" in {
        val openSuite = suiteNode("AuditSuite", BuiltExecution.unclosed)()
        val endedSuite = suiteNode("LedgerSuite")(testNode("posts", succeededAt(10L)))
        charactersOf(stateOfRunHolding(openSuite, endedSuite)) shouldBe ".AR"
      }

      "give a module's results without an end time by run, then its ignored tests, then its own failure" in {
        def runWithOpenSuite(suite: String): BuiltRun =
          runHolding(suiteNode(suite, BuiltExecution.unclosed)(testNode("divides", BuiltExecution.ignored)))
        val failedModule = builtModule(
          Vector(runWithOpenSuite("AuditSuite"), runWithOpenSuite("LedgerSuite")),
          attachments = Attachments(Vector("the module failed"), Vector.empty),
          endedAt = Some(0L)
        )
        charactersOf(consolidationOf(Vector(failedModule))) shouldBe "ARARIIM"
      }
    }
  }
}
