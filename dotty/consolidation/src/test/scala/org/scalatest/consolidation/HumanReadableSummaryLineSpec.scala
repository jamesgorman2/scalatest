package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestClassName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableSummaryLineSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  Feature("The human-readable output ends with one unindented summary line") {

    Scenario("The final counts end the human-readable output") {
      val consolidation = started()
      val coreTest = consolidation.module(core)
      coreTest.start()
      coreTest.addTestClasses(Vector("samples.StackSuite", "samples.QueueSuite").map(TestClassName(_)))

      Given("one test class has succeeded with 2 tests")
      runHolding(suiteNode("StackSuite")(testNode("pushes", BuiltExecution.succeeded), testNode("pops", BuiltExecution.succeeded))).addedTo(coreTest)

      And("one test class is not run")
      coreTest.workersEnded(halted = true)
      coreTest.end()

      When("the human-readable output is written")
      val output = humanReadableOutputOf(consolidation.endInto())

      Then("its last line should be `Suites: 1/2: 1 succeeded. Tests: 2/2: 2 succeeded`")
      output.plainSummaryLine.trim shouldBe "Suites: 1/2: 1 succeeded. Tests: 2/2: 2 succeeded"

      And("its last line should not be indented")
      output.plainSummaryLine should not startWith " "
    }

    Scenario("A test that runs twice counts twice") {
      Given("an event log of a test that fails, then runs again and succeeds")
      val eventLog =
        """
        run started
        structure
          suite "RetrySuite", class "samples.RetrySuite"
            test "flaky", label "- flaky"
        suite "RetrySuite": SuiteStarting
        test "flaky": TestStarting
        test "flaky": TestFailed(throwable: java.lang.IllegalStateException "not yet")
        test "flaky" execution 2: TestStarting
        test "flaky" execution 2: TestSucceeded
        suite "RetrySuite": SuiteCompleted
        run ended completed
        """

      When("the library consolidates it")
      val output = outputOfEndedModuleAfterRunOf(eventLog)

      Then("the summary line counts each execution of the test")
      output.summaryLineParts.tests shouldBe CountedNodes("2/2", Vector("1 succeeded", "1 failed"))
    }
  }

  Feature("An attributed suite or test is not counted") {

    Scenario("Two sibling suites sharing a suite ID run in reverse order, each running the test the other registered") {
      Given("an event log of two suites sharing a suite ID, in which each suite's registered test is attributed to the test the other ran")
      val eventLog =
        """
        run started
        structure
          suite "PairSuites", class "samples.PairSuites"
            suite "ModeSuite", class "samples.ModeSuite"
              test "fast", label "- fast"
            suite "ModeSuite", class "samples.ModeSuite"
              test "slow", label "- slow"
        suite "PairSuites": SuiteStarting
        structure under suite "PairSuites"
          suite "ModeSuite" #1, class "samples.ModeSuite"
            test "slow", label "- slow"
        test "slow" #2: TestStarting
        test "slow" #2: TestSucceeded
        structure under suite "PairSuites"
          suite "ModeSuite" #2, class "samples.ModeSuite"
            test "fast", label "- fast"
        test "fast" #2: TestStarting
        test "fast" #2: TestSucceeded
        suite "PairSuites": SuiteCompleted
        run ended completed
        """

      When("the library consolidates it")
      val output = outputOfEndedModuleAfterRunOf(eventLog)

      Then("the summary line counts the two tests that ran, and neither attributed test")
      output.summaryLineParts.tests.endedOfExpected shouldBe "2/2"
    }

    Scenario("A suite registered at two places runs at one") {
      Given("an event log of two suites sharing a suite ID, of which only the first runs, so the second and its test are attributed")
      val eventLog =
        """
        run started
        structure
          suite "TwinSuites", class "samples.TwinSuites"
            suite "InnerSuite", class "samples.InnerSuite"
              scope "A Stack", label "A Stack"
                test "pops", label "- pops"
            suite "InnerSuite", class "samples.InnerSuite"
              scope "A Stack", label "A Stack"
                test "pops", label "- pops"
        suite "TwinSuites": SuiteStarting
        suite "InnerSuite" #1: SuiteStarting
        scope "A Stack" #1: ScopeOpened
        test "pops" #1: TestStarting
        test "pops" #1: TestSucceeded
        scope "A Stack" #1: ScopeClosed
        suite "InnerSuite" #1: SuiteCompleted
        suite "TwinSuites": SuiteCompleted
        run ended completed
        """

      When("the library consolidates it")
      val output = outputOfEndedModuleAfterRunOf(eventLog)

      Then("the summary line counts the suites and the test that ran, and neither the attributed suite nor its test")
      output.summaryLineParts.suites.endedOfExpected shouldBe "2/2"
      output.summaryLineParts.tests.endedOfExpected shouldBe "1/1"
    }
  }
}
