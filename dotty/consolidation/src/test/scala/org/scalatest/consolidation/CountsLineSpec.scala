package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.events.TestClassName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class CountsLineSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with ConsolidatedRuns {

  private val app: ModuleName = ModuleName("app.test")

  private val stackSuiteStarts: String = suiteStarts("StackSuite", "pushes", "pops")

  private val queueSuiteStarts: String = suiteStarts("QueueSuite", "enqueues")

  private def suiteStarts(suite: String, tests: String*): String = eventLogOfStartedSuite(suite, structureOfTests(tests*))

  private def structureOfTests(tests: String*): String = tests.map(test => s"""test "$test", label "- $test"""").mkString("\n")

  private def suiteCompletes(suite: String): String = s"""suite "$suite": SuiteCompleted"""

  private def suiteAborts(suite: String): String = s"""suite "$suite": SuiteAborted(message: "database unreachable")"""

  private def testStarts(test: String): String = s"""test "$test": TestStarting"""

  private def testEnds(test: String, closingEvent: String): String = s"""${testStarts(test)}\ntest "$test": $closingEvent"""

  private def testSucceeds(test: String): String = testEnds(test, "TestSucceeded")

  private def testFails(test: String): String = testEnds(test, """TestFailed(message: "2 did not equal 3")""")

  private def addTestClasses(consolidation: ConsolidatedTestResultStateBuilder, name: ModuleName, suites: String*): Unit =
    consolidation.module(name).addTestClasses(suites.map(suite => TestClassName(s"samples.$suite")))

  private def colourMarkedCountsLineOf(consolidation: ConsolidatedTestResultStateBuilder): String =
    ConsolidatedRuns.withColoursMarked(CountsLine.of(consolidation.state).map(_.rendered(coloured = true)).mkString)

  private def countsLineOf(consolidation: ConsolidatedTestResultStateBuilder): String =
    CountsLine.of(consolidation.state).map(_.rendered(coloured = false)).mkString

  private def partsOfCountsLineOf(consolidation: ConsolidatedTestResultStateBuilder): CountsLineParts = CountsLineParts.of(countsLineOf(consolidation))

  /** A module whose test classes are known, and whose only test worker reports its run's events one step at a time. */
  private final class RunningModule(consolidation: ConsolidatedTestResultStateBuilder, name: ModuleName, testClasses: String*) {

    private val module = consolidation.module(name)
    module.start()
    addTestClasses(consolidation, name, testClasses*)
    private val run = module.addRun(Some(workerAt(0, 0)))
    private var reported = Vector.empty[String]
    private var eventsReported = 0

    def report(eventLogParts: String*): Unit = {
      reported = reported ++ eventLogParts
      // An event can name only the nodes of structures that are built with it, so the earlier events are built again.
      val events = runEventsOf(reported*)
      events.drop(eventsReported).foreach(run.add)
      eventsReported = events.size
    }

    def testWorkerDies(): Unit = {
      run.workerEnded(result = None)
      run.end()
      module.workersEnded(halted = false)
    }

    def testWorkerEndsAfterRunCompletes(): Unit = {
      report(runCompletes)
      testWorkerEnds(halted = false)
    }

    def testWorkerEndsAfterRunHalts(): Unit = {
      report("run: RunStopped\nrun ended stopped")
      testWorkerEnds(halted = true)
    }

    def noTestsMatched(): Unit = module.noTestsMatched()

    def end(): Unit = module.end()

    private def testWorkerEnds(halted: Boolean): Unit = {
      run.workerEnded(resultWithoutEntries)
      run.end()
      module.workersEnded(halted)
    }
  }

  Feature("Counts line") {

    Rule("The counts line groups what has ended by how it ended") {

      Scenario("A count of zero is left out") {
        Given("`StackSuite` is the only test class")
        val consolidation = started()
        val coreTest = new RunningModule(consolidation, core, "StackSuite")

        And("both tests of `StackSuite` have succeeded")
        coreTest.report(stackSuiteStarts, testSucceeds("pushes"), testSucceeds("pops"))

        When("`StackSuite` ends")
        coreTest.report(suiteCompletes("StackSuite"))

        Then("the counts line should be `Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded`")
        countsLineOf(consolidation) shouldBe "Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded"
      }

      Scenario("Every way of ending is shown with its count") {
        val consolidation = started()
        val coreTest = new RunningModule(consolidation, core, "StackSuite", "QueueSuite", "LedgerSuite")

        Given("3 suites have ended:\n" + DataTable.of("counted as", "suites")(Vector("succeeded", "1"), Vector("failed", "1"), Vector("aborted", "1")))
        And(
          "their tests have ended:\n" + DataTable.of("outcome", "tests")(
            Vector("succeeded", "5"),
            Vector("failed", "1"),
            Vector("canceled", "1"),
            Vector("ignored", "1"),
            Vector("pending", "1")
          )
        )
        val succeeding = Vector("pushes", "pops", "peeks", "clears", "grows")
        coreTest.report(suiteStarts("StackSuite", (succeeding ++ Vector("shrinks", "sorts"))*))
        coreTest.report(succeeding.map(testSucceeds)*)
        coreTest.report("""test "shrinks": TestIgnored""", testEnds("sorts", "TestPending"), suiteCompletes("StackSuite"))
        coreTest.report(suiteStarts("QueueSuite", "enqueues", "dequeues"))
        coreTest.report(testFails("enqueues"), testEnds("dequeues", """TestCanceled(message: "no queue")"""), suiteCompletes("QueueSuite"))
        coreTest.report(suiteStarts("LedgerSuite"), suiteAborts("LedgerSuite"))

        When("the last module ends")
        coreTest.testWorkerEndsAfterRunCompletes()
        coreTest.end()

        val expected = "Suites: 3/3: 1 succeeded, 1 failed, 1 aborted. Tests: 9/9: 5 succeeded, 1 failed, 1 canceled, 1 ignored, 1 pending"
        Then(s"the counts line should be `$expected`")
        countsLineOf(consolidation) shouldBe expected
      }

      Seq(
        ("all its tests succeeded", Vector(testSucceeds("opens"), testSucceeds("closes"), suiteCompletes("LedgerSuite")), "succeeded"),
        ("one of its tests is pending", Vector(testSucceeds("opens"), testEnds("closes", "TestPending"), suiteCompletes("LedgerSuite")), "succeeded"),
        ("one of its tests failed", Vector(testSucceeds("opens"), testFails("closes"), suiteCompletes("LedgerSuite")), "failed"),
        (
          "one of its tests was canceled",
          Vector(testSucceeds("opens"), testEnds("closes", """TestCanceled(message: "no ledger")"""), suiteCompletes("LedgerSuite")),
          "failed"
        ),
        ("its constructor threw", Vector(suiteAborts("LedgerSuite")), "aborted")
      ).foreach { (whatHappened, events, countedAs) =>
        Scenario(s"A suite is counted by what happened in it: $whatHappened") {
          Given("`LedgerSuite` is the only test class")
          val consolidation = started()
          val coreTest = new RunningModule(consolidation, core, "LedgerSuite")

          When(s"`LedgerSuite` ends after $whatHappened")
          val tests = if (countedAs == "aborted") Vector.empty else Vector("opens", "closes")
          coreTest.report(suiteStarts("LedgerSuite", tests*) +: events*)

          Then(s"the counts line should count 1 suite as $countedAs")
          partsOfCountsLineOf(consolidation).suites.byEnding shouldBe Vector(s"1 $countedAs")
        }
      }

      Scenario("A failure in a nested suite counts for the suite around it too") {
        Given("`LedgerSuite` contains the nested suite `AuditSuite`")
        val consolidation = started()
        val coreTest = new RunningModule(consolidation, core, "LedgerSuite")
        coreTest.report(
          eventLogOfStartedSuite(
            "LedgerSuite",
            """
            suite "AuditSuite", class "samples.AuditSuite"
              test "audits", label "- audits"
            """
          )
        )

        And("the only test of `AuditSuite` has failed")
        coreTest.report("""suite "AuditSuite": SuiteStarting""", testFails("audits"), suiteCompletes("AuditSuite"))

        When("`LedgerSuite` ends")
        coreTest.report(suiteCompletes("LedgerSuite"))

        Then("the counts line should be `Suites: 2/2: 2 failed. Tests: 1/1: 1 failed`")
        countsLineOf(consolidation) shouldBe "Suites: 2/2: 2 failed. Tests: 1/1: 1 failed"
      }

      Scenario("A test without a result counts only towards the tests expected") {
        Given("`LedgerSuite` is the only test class")
        val consolidation = started()
        val coreTest = new RunningModule(consolidation, core, "LedgerSuite")

        And("one of its 3 tests has succeeded")
        coreTest.report(suiteStarts("LedgerSuite", "opens", "balances", "closes"), testSucceeds("opens"))

        And("a second test of `LedgerSuite` is running")
        coreTest.report(testStarts("balances"))

        When("the test worker of `LedgerSuite` dies")
        coreTest.testWorkerDies()

        Then("the counts line should be `Suites: 1/1: 1 aborted. Tests: 1/3: 1 succeeded`")
        countsLineOf(consolidation) shouldBe "Suites: 1/1: 1 aborted. Tests: 1/3: 1 succeeded"
      }

      Seq(
        ("suite", "succeeded", suiteCompletes("LedgerSuite"), "green"),
        ("suite", "failed", s"${testFails("opens")}\n${suiteCompletes("LedgerSuite")}", "red"),
        ("suite", "aborted", suiteAborts("LedgerSuite"), "red"),
        ("test", "succeeded", testSucceeds("opens"), "green"),
        ("test", "failed", testFails("opens"), "red"),
        ("test", "canceled", testEnds("opens", """TestCanceled(message: "no ledger")"""), "yellow"),
        ("test", "ignored", """test "opens": TestIgnored""", "yellow"),
        ("test", "pending", testEnds("opens", "TestPending"), "yellow")
      ).foreach { (node, countedAs, events, colour) =>
        Scenario(s"Each count has the colour of what it counts: a $node that is counted as $countedAs") {
          Given("the counts line is written in colour")
          val consolidation = started()
          def countsLine: String = colourMarkedCountsLineOf(consolidation)

          When(s"a $node is counted as $countedAs")
          new RunningModule(consolidation, core, "LedgerSuite").report(suiteStarts("LedgerSuite", "opens"), events)

          Then(s"`1 $countedAs` should be $colour in the counts line")
          val Array(suites, tests) = countsLine.split("Tests: "): @unchecked
          (if (node == "suite") suites else tests) should include(s"{$colour}1 $countedAs{reset}")

          And("the text of the counts line outside these counts should be cyan")
          countsLine.replaceAll("""\{[a-z]+\}[0-9]+ [a-z]+\{reset\}""", "") should fullyMatch regex """(\{cyan\}[^{]+\{reset\})+"""
        }
      }
    }

    Rule("A number expected is marked with a plus sign until every test class is known and every suite has started") {

      Scenario("The suites expected are marked while a module's test classes are unknown") {
        Given("Priya is running the tests of `core.test` and `app.test`")
        val consolidation = started()
        Vector(core, app).foreach(consolidation.module(_).start())

        When("the 2 test classes of `core.test` become known")
        addTestClasses(consolidation, core, "StackSuite", "QueueSuite")

        Then("the counts line should be `Suites: 0/2+. Tests: 0/0+`")
        countsLineOf(consolidation) shouldBe "Suites: 0/2+. Tests: 0/0+"
      }

      Seq[(String, ConsolidatedTestResultStateBuilder => Unit, String)](
        ("has its 1 test class become known", addTestClasses(_, app, "LedgerSuite"), "3"),
        ("ends because it did not compile", _.module(app).failedToStart("app.test did not compile"), "2")
      ).foreach { (event, happens, expected) =>
        Scenario(s"The suites expected are not marked once no module can add any: `app.test` $event") {
          Given("Priya is running the tests of `core.test` and `app.test`")
          val consolidation = started()
          Vector(core, app).foreach(consolidation.module)

          And("the 2 test classes of `core.test` are known")
          addTestClasses(consolidation, core, "StackSuite", "QueueSuite")

          When(s"`app.test` $event")
          happens(consolidation)

          Then(s"the counts line should give the suites expected as `$expected`")
          partsOfCountsLineOf(consolidation).suites.expected shouldBe expected
        }
      }

      Scenario("The tests expected are marked while a suite has not started") {
        Given("the only test classes are `StackSuite` and `QueueSuite`")
        val consolidation = started()
        val coreTest = new RunningModule(consolidation, core, "StackSuite", "QueueSuite")

        When("`StackSuite`, which has 2 tests, starts")
        coreTest.report(stackSuiteStarts)

        Then("the counts line should show the tests as `0/2+`")
        partsOfCountsLineOf(consolidation).tests.endedOfExpected shouldBe "0/2+"
      }

      Scenario("The tests expected are not marked once the last suite starts") {
        Given("the only test classes are `StackSuite` and `QueueSuite`")
        val consolidation = started()
        val coreTest = new RunningModule(consolidation, core, "StackSuite", "QueueSuite")

        And("`StackSuite`, which has 2 tests, has started")
        coreTest.report(stackSuiteStarts)

        When("`QueueSuite`, which has 1 test, starts")
        coreTest.report(queueSuiteStarts)

        Then("the counts line should show the tests as `0/3`")
        partsOfCountsLineOf(consolidation).tests.endedOfExpected shouldBe "0/3"
      }

      Seq[(String, RunningModule => Unit, String)](
        ("the test worker dies", _.testWorkerDies(), "Suites: 1/2: 1 aborted. Tests: 1/2: 1 failed"),
        (
          "the module ends after `scalatest/test` halted on the failure",
          { coreTest =>
            coreTest.report("run halted on failure", suiteCompletes("StackSuite"))
            coreTest.testWorkerEndsAfterRunHalts()
            coreTest.end()
          },
          "Suites: 1/2: 1 failed. Tests: 1/2: 1 failed"
        )
      ).foreach { (event, happens, countsLine) =>
        Scenario(s"The tests expected are not marked once the remaining suites cannot start: $event") {
          Given("the only test classes are `StackSuite` and `QueueSuite`")
          val consolidation = started()
          val coreTest = new RunningModule(consolidation, core, "StackSuite", "QueueSuite")

          And("`StackSuite` has 2 tests, of which one has failed")
          coreTest.report(stackSuiteStarts, testFails("pushes"))

          // The test worker starts on `QueueSuite` only once a step reports it.
          And("`QueueSuite` is waiting for the only test worker")

          When(event)
          happens(coreTest)

          Then(s"the counts line should be `$countsLine`")
          countsLineOf(consolidation) shouldBe countsLine
        }
      }

      Scenario("A test that a running suite adds raises the tests expected") {
        Given("every suite has started")
        val consolidation = started()
        val coreTest = new RunningModule(consolidation, core, "StackSuite", "QueueSuite")

        And("the counts line shows the tests as `0/3`")
        coreTest.report(stackSuiteStarts, queueSuiteStarts)

        When("`StackSuite` adds a test")
        coreTest.report(structureOf("StackSuite", structureOfTests("pushes", "pops", "peeks")))

        Then("the counts line should show the tests as `0/4`")
        partsOfCountsLineOf(consolidation).tests.endedOfExpected shouldBe "0/4"
      }
    }

    Rule("The counts leave out a module in which no test matched") {

      Scenario("The counts fall once a module turns out to have no test that matched") {
        Given("the only suite of `core.test` has succeeded with 2 tests")
        val consolidation = started()
        val coreTest = new RunningModule(consolidation, core, "StackSuite")
        coreTest.report(stackSuiteStarts, testSucceeds("pushes"), testSucceeds("pops"), suiteCompletes("StackSuite"))

        And("the only suite of `app.test` has ended without a test that matches the filter")
        val appTest = new RunningModule(consolidation, app, "LedgerSuite")
        appTest.report(suiteStarts("LedgerSuite"), suiteCompletes("LedgerSuite"))

        And("the counts line is `Suites: 2/2: 2 succeeded. Tests: 2/2: 2 succeeded`")

        When("`app.test` ends")
        appTest.testWorkerEndsAfterRunCompletes()
        appTest.noTestsMatched()
        appTest.end()

        Then("the counts line should be `Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded`")
        countsLineOf(consolidation) shouldBe "Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded"
      }
    }
  }
}
