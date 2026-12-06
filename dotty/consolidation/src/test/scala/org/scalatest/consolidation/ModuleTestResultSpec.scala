package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class ModuleTestResultSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with BuiltTreeRuns with JsonOutputs {

  private val calculatorSuiteStructure = structureOf("CalculatorSuite", addsTest)

  private def runPartOf(events: String*): TestRunPart = TestRunPart.Events(events.mkString("\n"))

  private val runWithNoSuite = RunOfBuiltTree(TestRunPart.Events(completedRunOf()), Vector.empty)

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
        val run = RunOfBuiltTree(
          runOfCalculatorSuite(testEvents.map(event => s"""test "adds": $event""")*),
          calculatorSuiteHolding(addsTestEndedAs(nodeOutcome))
        )
        val consolidation = startedOnBuiltTrees()

        When("the run is added")
        consolidation.addRunOf(run)

        Then("the module has a test result")
        consolidation.hasTestResult(module) shouldBe true
      }
    }

    Scenario("A run that reports a suite as aborted gives its module a test result") {
      Given("a run of the module whose event stream reports the suite `CalculatorSuite` as aborted before its tests run")
      val run = RunOfBuiltTree(
        TestRunPart.Events(
          completedRunOf(calculatorSuiteStructure, """suite "CalculatorSuite": SuiteStarting""", """suite "CalculatorSuite": SuiteAborted""")
        ),
        calculatorSuiteEndedAs(NodeOutcome.Aborted)()
      )
      val consolidation = startedOnBuiltTrees()

      When("the run is added")
      consolidation.addRunOf(run)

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
      val consolidation = startedOnBuiltTrees()

      When("the module is given a run that reports no suite, and a run whose suite completes with only a scope in it")
      consolidation.addRunOf(runWithNoSuite)
      consolidation.addRunOf(runWithOnlyAScope)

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
        val consolidation = startedOnBuiltTrees()

        When(s"the module is given a run that reports no suite $order a run that reports the test `adds` as succeeded")
        runs.foreach(run => consolidation.addRunOf(run))

        Then("the module has a test result")
        consolidation.hasTestResult(module) shouldBe true
      }
    }

    Scenario("A suite that the consolidation reports as not run gives its module no test result") {
      Given("a run of the module whose structure holds the suite `CalculatorSuite` but reports no event for it")
      val json = new RecordingJsonWriter
      val consolidation = startedOnBuiltTrees()
      consolidation.addRunOf(
        RunOfBuiltTree(
          TestRunPart.Events(completedRunOf(calculatorSuiteStructure)),
          assembledTopLevelSuites(suiteNode("CalculatorSuite", BuiltExecution.notRun)())
        )
      )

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
      val consolidation = startedOnBuiltTrees()
      consolidation.addRunOf(
        RunOfBuiltTree(
          runOfCalculatorSuiteHolding(s"$addsTest, ignored"),
          calculatorSuiteHolding(testNode("adds", BuiltExecution.ignored).copy(ignored = true))
        )
      )

      Then("the module has no test result")
      consolidation.hasTestResult(module) shouldBe false

      And("once the consolidation ends and is written, the JSON output shows the test as ignored")
      consolidation.endInto(json)
      json.node(NodeKind.Test, "adds")("outcome") shouldBe text("ignored")
    }

    Scenario("A run that aborts while a test is running gives its module no test result") {
      Given("a run of the module that aborts while the test `adds` is running")
      val json = new RecordingJsonWriter
      val consolidation = startedOnBuiltTrees()
      consolidation.addRunOf(
        RunOfBuiltTree(
          runPartOf(
            "run started",
            calculatorSuiteStructure,
            """suite "CalculatorSuite": SuiteStarting""",
            """test "adds": TestStarting""",
            "run: RunAborted",
            "run ended aborted"
          ),
          calculatorSuiteEndedAs(NodeOutcome.Aborted)(addsTestEndedAs(NodeOutcome.Aborted))
        )
      )

      Then("the module has no test result")
      consolidation.hasTestResult(module) shouldBe false

      And("once the consolidation ends and is written, the JSON output shows the suite and the test as aborted")
      consolidation.endInto(json)
      Vector(json.node(NodeKind.Suite, "CalculatorSuite"), json.node(NodeKind.Test, "adds")).map(_("outcome")) shouldBe Vector(text("aborted"), text("aborted"))
    }

    Scenario("A test that the consolidation aborts for having no closing event, in a run that completed, gives its module no test result") {
      Given("a run of the module that completed while the test `adds` had sent only the info `adding`")
      val consolidation = started()

      When("the run is added")
      consolidation.addRunOf(runOfCalculatorSuite("""test "adds": InfoProvided(message: "adding")"""))

      Then("the module has no test result")
      consolidation.hasTestResult(module) shouldBe false
    }

    Scenario("A module has a test result as soon as its run reports a test's outcome, before the run's event stream ends") {
      Given("a run of the module being fed, which has started the test `adds`")
      val untilTestStarts = runPartOf("run started", calculatorSuiteStructure, """suite "CalculatorSuite": SuiteStarting""", """test "adds": TestStarting""")
      val fromTestOutcome = runPartOf("""test "adds": TestSucceeded""", """suite "CalculatorSuite": SuiteCompleted""", "run ended completed")
      val events = runEventsOf(untilTestStarts, fromTestOutcome)
      val testOutcomeIndex = runEventsOf(untilTestStarts).size
      val consolidation = startedOnBuiltTrees()
      consolidation.addRun(calculatorSuiteWithAddsSucceeded) { feed =>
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
}
