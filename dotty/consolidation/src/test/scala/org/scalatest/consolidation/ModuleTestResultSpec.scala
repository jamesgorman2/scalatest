package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class ModuleTestResultSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs {

  private final case class RunOfBuiltTree(eventStream: TestRunPart, topLevelSuites: Vector[AssembledNode])

  private val calculatorSuiteStructure = structureOf("CalculatorSuite", addsTest)

  private def runPartOf(events: String*): TestRunPart = TestRunPart.Events(events.mkString("\n"))

  private val runWithNoSuite = RunOfBuiltTree(TestRunPart.Events(completedRunOf()), Vector.empty)

  private val runWithAddsSucceeded = RunOfBuiltTree(runWithSucceededTest, calculatorSuiteWithAddsSucceeded)

  Feature("Whether a module has a test result") {

    Scenario("A module that has no run has no test result, though another module has one") {
      Given("a consolidation whose only run belongs to another module and reports a test as succeeded")
      val consolidation = startedWithOtherModuleCompleted()

      Then("the other module has a test result")
      consolidation.hasTestResult(otherModule) shouldBe true

      And("the module, which has no run, has none")
      consolidation.hasTestResult(module) shouldBe false
    }

    for (
      (outcome, testEvents, nodeOutcome) <- Vector(
        ("succeeded", Vector("TestStarting", "TestSucceeded"), NodeOutcome.Succeeded),
        ("failed", Vector("TestStarting", "TestFailed"), NodeOutcome.Failed),
        ("ignored", Vector("TestIgnored"), NodeOutcome.Ignored),
        ("pending", Vector("TestStarting", "TestPending"), NodeOutcome.Pending),
        ("canceled", Vector("TestStarting", "TestCanceled"), NodeOutcome.Canceled)
      )
    ) {
      Scenario(s"A run that reports a test as $outcome gives its module a test result") {
        Given(s"a run of the module whose event stream reports the test `adds` as $outcome")
        val consolidation = startedAssemblingRunsAs(calculatorSuiteHolding(addsTestEndedAs(nodeOutcome)))

        When("the run is added")
        consolidation.addRunOf(runOfCalculatorSuite(testEvents.map(event => s"""test "adds": $event""")*))

        Then("the module has a test result")
        consolidation.hasTestResult(module) shouldBe true
      }
    }

    Scenario("A run that reports a suite as aborted gives its module a test result") {
      Given("a run of the module whose event stream reports the suite `CalculatorSuite` as aborted before its tests run")
      val consolidation = startedAssemblingRunsAs(calculatorSuiteEndedAs(NodeOutcome.Aborted)())

      When("the run is added")
      consolidation.addRunOf(
        TestRunPart.Events(
          completedRunOf(calculatorSuiteStructure, """suite "CalculatorSuite": SuiteStarting""", """suite "CalculatorSuite": SuiteAborted""")
        )
      )

      Then("the module has a test result")
      consolidation.hasTestResult(module) shouldBe true
    }

    Scenario("Runs whose event streams report no test's outcome and no suite as aborted give their module no test result") {
      Given("a consolidation")
      val runWithOnlyAScope = RunOfBuiltTree(
        runOfCalculatorSuiteHolding(
          """scope "A calculator", label "A calculator"""",
          """scope "A calculator": ScopeOpened""",
          """scope "A calculator": ScopeClosed"""
        ),
        calculatorSuiteHolding(scopeNode("A calculator")())
      )
      val consolidation = startedAssembling(runWithNoSuite, runWithOnlyAScope)

      When("the module is given a run that reports no suite, and a run whose suite completes with only a scope in it")
      consolidation.addRunOf(runWithNoSuite.eventStream)
      consolidation.addRunOf(runWithOnlyAScope.eventStream)

      Then("the module has no test result")
      consolidation.hasTestResult(module) shouldBe false
    }

    for (
      (order, runs) <- Vector(
        "before" -> Vector(runWithNoSuite, runWithAddsSucceeded),
        "after" -> Vector(runWithAddsSucceeded, runWithNoSuite)
      )
    ) {
      Scenario(s"A module has a test result when a run that reports no suite is added $order a run that reports a test as succeeded") {
        Given("a consolidation")
        val consolidation = startedAssembling(runs*)

        When(s"the module is given a run that reports no suite $order a run that reports the test `adds` as succeeded")
        runs.foreach(run => consolidation.addRunOf(run.eventStream))

        Then("the module has a test result")
        consolidation.hasTestResult(module) shouldBe true
      }
    }

    Scenario("A suite that the consolidation reports as not run gives its module no test result") {
      Given("a run of the module whose structure holds the suite `CalculatorSuite` but reports no event for it")
      val json = new RecordingJsonWriter
      val consolidation = startedAssemblingRunsAs(
        assembledTopLevelSuites(suiteNode("CalculatorSuite", BuiltExecution(outcome = Some(NodeOutcome.NotRun), index = None))())
      )
      consolidation.addRunOf(TestRunPart.Events(completedRunOf(calculatorSuiteStructure)))

      Then("the module has no test result")
      consolidation.hasTestResult(module) shouldBe false

      And("once the consolidation ends and is written, the JSON output shows the suite as aborted with reason not run")
      consolidation.endInto(json)
      val suite = json.node(NodeKind.Suite, "CalculatorSuite")
      (suite("outcome"), suite("reason")) shouldBe ((text("aborted"), text("notRun")))
    }

    Scenario("A test that its suite's structure marks ignored, with no event reporting it as ignored, gives its module no test result") {
      Given("a run of the module whose suite `CalculatorSuite` starts and completes, and whose structure marks the test `adds` ignored")
      val json = new RecordingJsonWriter
      val consolidation = startedAssemblingRunsAs(
        calculatorSuiteHolding(testNode("adds", BuiltExecution(outcome = Some(NodeOutcome.Ignored), index = None)).copy(ignored = true))
      )
      consolidation.addRunOf(runOfCalculatorSuiteHolding(s"$addsTest, ignored"))

      Then("the module has no test result")
      consolidation.hasTestResult(module) shouldBe false

      And("once the consolidation ends and is written, the JSON output shows the test as ignored")
      consolidation.endInto(json)
      json.node(NodeKind.Test, "adds")("outcome") shouldBe text("ignored")
    }

    Scenario("A run that aborts while a test is running gives its module no test result") {
      Given("a run of the module that aborts while the test `adds` is running")
      val json = new RecordingJsonWriter
      val consolidation = startedAssemblingRunsAs(calculatorSuiteEndedAs(NodeOutcome.Aborted)(addsTestEndedAs(NodeOutcome.Aborted)))
      consolidation.addRunOf(
        runPartOf(
          "run started",
          calculatorSuiteStructure,
          """suite "CalculatorSuite": SuiteStarting""",
          """test "adds": TestStarting""",
          "run: RunAborted",
          "run ended aborted"
        )
      )

      Then("the module has no test result")
      consolidation.hasTestResult(module) shouldBe false

      And("once the consolidation ends and is written, the JSON output shows the suite and the test as aborted")
      consolidation.endInto(json)
      Vector(json.node(NodeKind.Suite, "CalculatorSuite"), json.node(NodeKind.Test, "adds")).map(_("outcome")) shouldBe Vector(text("aborted"), text("aborted"))
    }

    Scenario("A module has a test result as soon as its run reports a test's outcome, before the run's event stream ends") {
      Given("a run of the module being fed, which has started the test `adds`")
      val untilTestStarts = runPartOf("run started", calculatorSuiteStructure, """suite "CalculatorSuite": SuiteStarting""", """test "adds": TestStarting""")
      val fromTestOutcome = runPartOf("""test "adds": TestSucceeded""", """suite "CalculatorSuite": SuiteCompleted""", "run ended completed")
      val events = runEventsOf(untilTestStarts, fromTestOutcome)
      val testOutcomeIndex = runEventsOf(untilTestStarts).size
      val consolidation = startedAssemblingRunsAs(calculatorSuiteWithAddsSucceeded)
      consolidation.addRun(module) { feed =>
        events.take(testOutcomeIndex).foreach(event => feed.add(event))

        Then("before the test's outcome is fed, the module has no test result")
        consolidation.hasTestResult(module) shouldBe false

        When("the run reports the test as succeeded")
        feed.add(events(testOutcomeIndex))

        Then("the module has a test result before the run's event stream ends")
        consolidation.hasTestResult(module) shouldBe true
        events.drop(testOutcomeIndex + 1).foreach(event => feed.add(event))
      }
    }
  }

  private def startedAssembling(runs: RunOfBuiltTree*): Consolidation = startedAssemblingRunsAs(runs.map(_.topLevelSuites)*)
}
