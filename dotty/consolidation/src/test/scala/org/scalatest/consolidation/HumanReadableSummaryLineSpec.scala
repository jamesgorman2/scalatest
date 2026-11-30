package org.scalatest.consolidation

import org.scalatest.Assertion
import org.scalatest.GivenWhenThen
import org.scalatest.events.RunOutcome
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableSummaryLineSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private def outputOfRunEndedAs(outcome: RunOutcome)(topLevelSuites: BuiltNode.Suite*): ColourMarkedOutput =
    outputOfRuns(assembledRun(assembledEventStream(topLevelSuites, outcome = Some(outcome))))

  private def endedAs(outcome: NodeOutcome): BuiltExecution = BuiltExecution.endedAs(outcome)

  private val ignored: BuiltExecution = BuiltExecution.neverStartedAs(NodeOutcome.Ignored)

  private def shouldShowTheModuleLineFirstAndIndentEveryOtherTreeLine(output: ColourMarkedOutput): Assertion = {
    output.lines.head shouldBe "{cyan}[core.test]{reset}"
    all(output.treeLines.tail) should startWith(" ")
  }

  Feature("The human-readable output ends with one unindented summary line, each part in the colour of a line of its kind and every other character cyan") {

    Scenario("A run with a test of every outcome, an aborted suite and a suite not run") {
      Given("an event log of a suite whose tests succeed, fail, are ignored, pending and cancelled, a suite that aborts, and a suite that does not start")
      val stackFunSuite = suiteNode("StackFunSuite")(
        testNode("is empty", BuiltExecution.succeeded),
        testNode("pushes", BuiltExecution.succeeded),
        testNode("pops", endedByFailure("""TestFailed(throwable: java.lang.IllegalStateException "not empty")""")),
        testNode("peeks", ignored),
        testNode("grows", endedAs(NodeOutcome.Pending)),
        testNode("shrinks", endedByFailure("""TestCanceled(throwable: org.scalatest.exceptions.TestCanceledException "no stack")"""))
      )
      val queueFunSuite = suiteNode("QueueFunSuite", endedByFailure("""SuiteAborted(throwable: java.lang.IllegalStateException "queue closed")"""))(
        testNode("enqueues", BuiltExecution.succeeded),
        testNode("dequeues", BuiltExecution.notRun)
      )
      val heapFunSuite = suiteNode("HeapFunSuite", BuiltExecution.notRun)(testNode("sifts", BuiltExecution.notRun))

      When("the library consolidates it")
      val output = outputOfRunEndedAs(RunOutcome.Completed)(stackFunSuite, queueFunSuite, heapFunSuite)

      Then("the summary line, unindented, follows the lines for `core.test`")
      shouldShowTheModuleLineFirstAndIndentEveryOtherTreeLine(output)
      output.summaryLine shouldBe
        "{cyan}Suites: 1 of 3 completed, {reset}{red}1 aborted{reset}" +
          "{cyan}. Tests: 6 of 8 run: {reset}{green}succeeded 3{reset}{cyan}, {reset}{red}failed 1{reset}" +
          "{cyan}, {reset}{yellow}canceled 1{reset}{cyan}, {reset}{yellow}ignored 1{reset}{cyan}, {reset}{yellow}pending 1{reset}"
    }

    Scenario("A run that aborts while a suite and a test are open") {
      Given("an event log of a run that aborts while a suite and one of its tests are open, before its last test starts")
      val stackFunSuite = suiteNode("StackFunSuite", endedAs(NodeOutcome.Aborted))(
        testNode("is empty", BuiltExecution.succeeded),
        testNode("pushes", endedAs(NodeOutcome.Aborted)),
        testNode("pops", BuiltExecution.notRun)
      )

      When("the library consolidates it")
      val output = outputOfRunEndedAs(RunOutcome.Aborted)(stackFunSuite)

      Then("the summary line counts the open suite as aborted, and the open and unstarted tests as expected and not run")
      output.summaryLine shouldBe
        "{cyan}Suites: 0 of 1 completed, {reset}{red}1 aborted{reset}" +
          "{cyan}. Tests: 1 of 3 run: {reset}{green}succeeded 1{reset}{cyan}, {reset}{red}failed 0{reset}" +
          "{cyan}, {reset}{yellow}canceled 0{reset}{cyan}, {reset}{yellow}ignored 0{reset}{cyan}, {reset}{yellow}pending 0{reset}"
    }

    Scenario("A test that runs twice counts twice") {
      Given("an event log of a test that fails, then runs again and succeeds")
      val retrySuite = suiteNode("RetrySuite")(
        testNode("flaky", endedByFailure("""TestFailed(throwable: java.lang.IllegalStateException "not yet")""")),
        testNode("flaky", BuiltExecution.succeeded.copy(index = Some(ExecutionIndex(2))))
      )

      When("the library consolidates it")
      val output = outputOfRunEndedAs(RunOutcome.Completed)(retrySuite)

      Then("the summary line counts each execution of the test")
      output.summaryLine shouldBe
        "{cyan}Suites: 1 of 1 completed, {reset}{red}0 aborted{reset}" +
          "{cyan}. Tests: 2 of 2 run: {reset}{green}succeeded 1{reset}{cyan}, {reset}{red}failed 1{reset}" +
          "{cyan}, {reset}{yellow}canceled 0{reset}{cyan}, {reset}{yellow}ignored 0{reset}{cyan}, {reset}{yellow}pending 0{reset}"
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
      val output = outputAssembledFrom(eventLog)

      Then("the summary line counts the two tests that ran, and neither attributed test")
      output.plainSummaryLine should include("Tests: 2 of 2 run")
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
      val output = outputAssembledFrom(eventLog)

      Then("the summary line counts the suites and the test that ran, and neither the attributed suite nor its test")
      output.plainSummaryLine should (include("Suites: 2 of 2 completed") and include("Tests: 1 of 1 run"))
    }
  }

  Feature("A part of the summary line keeps its colour where its count is 0") {

    Scenario("A run whose tests succeed, are ignored or are pending") {
      Given("an event log of a suite whose tests succeed, are ignored or are pending")
      val stackFunSuite = suiteNode("StackFunSuite")(
        testNode("is empty", BuiltExecution.succeeded),
        testNode("pushes", BuiltExecution.succeeded),
        testNode("peeks", ignored),
        testNode("grows", endedAs(NodeOutcome.Pending))
      )

      When("the library consolidates it")
      val output = outputOfRunEndedAs(RunOutcome.Completed)(stackFunSuite)

      Then("the summary line, unindented, follows the lines for `core.test`, with `0 aborted` and `failed 0` still red")
      shouldShowTheModuleLineFirstAndIndentEveryOtherTreeLine(output)
      output.summaryLine shouldBe
        "{cyan}Suites: 1 of 1 completed, {reset}{red}0 aborted{reset}" +
          "{cyan}. Tests: 3 of 3 run: {reset}{green}succeeded 2{reset}{cyan}, {reset}{red}failed 0{reset}" +
          "{cyan}, {reset}{yellow}canceled 0{reset}{cyan}, {reset}{yellow}ignored 1{reset}{cyan}, {reset}{yellow}pending 1{reset}"
    }
  }
}
