package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableOutcomeSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private def outputOfOutcomeSpecHolding(node: BuiltNode): ColourMarkedOutput = outputOfRunHolding(suiteNode("OutcomeSpec")(node))

  private def addsEndedAs(outcome: NodeOutcome): BuiltNode.Test = testNode("adds", BuiltExecution.endedAs(outcome))

  private val heapFunSuiteThatDidNotStart: BuiltNode.Suite =
    suiteNode("HeapFunSuite", BuiltExecution.notRun)(
      testNode("sifts", BuiltExecution.notRun),
      testNode("merges", BuiltExecution.ignored).copy(ignored = true)
    )

  private val abortedSpecWithTwoLineScopeOpen: BuiltNode.Suite =
    suiteNode("AbortedSpec", abortedByRuntimeException("database unreachable"))(
      scopeNode("A calculator", BuiltExecution.aborted)(addsEndedAs(NodeOutcome.Succeeded)).copy(label = "A calculator\nin base 2")
    )

  Feature("A scope's or test's line: its label, then its outcome's suffix") {

    Scenario("A test that succeeded shows its label alone, in green") {
      Given("an event log of a test that succeeded")
      val node = addsEndedAs(NodeOutcome.Succeeded)

      When("the library consolidates it")
      val output = outputOfOutcomeSpecHolding(node)

      Then("the test's line is its label, in green")
      output.unindentedTreeLines should contain("{green}- adds{reset}")
    }

    Scenario("A test that failed shows `*** FAILED ***`, in red") {
      Given("an event log of a test that failed")
      val node = testNode("adds", endedByFailure("TestFailed"))

      When("the library consolidates it")
      val output = outputOfOutcomeSpecHolding(node)

      Then("the test's line is its label and `*** FAILED ***`, in red")
      output.unindentedTreeLines should contain("{red}- adds *** FAILED ***{reset}")
    }

    Scenario("A test that was ignored shows `!!! IGNORED !!!`, in yellow") {
      Given("an event log of an ignored test whose label has no leading `- `")
      val node = addsEndedAs(NodeOutcome.Ignored).copy(label = "Scenario: adds", ignored = true)

      When("the library consolidates it")
      val output = outputOfOutcomeSpecHolding(node)

      Then("the test's line is its label and `!!! IGNORED !!!`, in yellow")
      output.unindentedTreeLines should contain("{yellow}Scenario: adds !!! IGNORED !!!{reset}")
    }

    Scenario("A test that is pending shows `(pending)`, in yellow") {
      Given("an event log of a pending test")
      val node = addsEndedAs(NodeOutcome.Pending)

      When("the library consolidates it")
      val output = outputOfOutcomeSpecHolding(node)

      Then("the test's line is its label and `(pending)`, in yellow")
      output.unindentedTreeLines should contain("{yellow}- adds (pending){reset}")
    }

    Scenario("A test that was cancelled shows `!!! CANCELED !!!`, in red") {
      Given("an event log of a cancelled test")
      val node = testNode("adds", endedByFailure("TestCanceled"))

      When("the library consolidates it")
      val output = outputOfOutcomeSpecHolding(node)

      Then("the test's line is its label and `!!! CANCELED !!!`, in red")
      output.unindentedTreeLines should contain("{red}- adds !!! CANCELED !!!{reset}")
    }

    Scenario("A scope with no outcome shows its label alone, in green") {
      Given("an event log of a scope that opened and closed around a test")
      val node = scopeNode("A calculator")(addsEndedAs(NodeOutcome.Succeeded))

      When("the library consolidates it")
      val output = outputOfOutcomeSpecHolding(node)

      Then("the scope's line is its label, in green")
      output.unindentedTreeLines should contain("{green}A calculator{reset}")
    }

    Scenario("A scope that is pending shows `(pending)`, in yellow") {
      Given("an event log of a pending scope whose label begins `- `")
      val node = scopeNode("A calculator", BuiltExecution.pending)().copy(label = "- A calculator")

      When("the library consolidates it")
      val output = outputOfOutcomeSpecHolding(node)

      Then("the scope's line is its label and `(pending)`, in yellow")
      output.unindentedTreeLines should contain("{yellow}- A calculator (pending){reset}")
    }

    Scenario("A scope whose label holds two lines shows its outcome's suffix on the last line") {
      Given("an event log of a suite that aborted while a scope whose label holds two lines was open")
      val suite = abortedSpecWithTwoLineScopeOpen

      When("the library consolidates it")
      val output = outputOfRunHolding(suite)

      Then("the last line of the scope's label carries `*** ABORTED ***`")
      output.plainTreeLines.map(_.trim) should contain("in base 2 *** ABORTED ***")
    }
  }

  Feature("Nodes without an outcome of their own when their suite aborts") {

    val abortedPartway =
      """
      run started
      structure
        suite "PartlyRunSpec", class "samples.PartlyRunSpec"
          test "ran", label "- ran"
          scope "Open", label "Open"
            test "in progress", label "- in progress"
          scope "Never opened", label "Never opened"
            test "never started", label "- never started"
          test "never reached", label "never reached"
      suite "PartlyRunSpec": SuiteStarting
      test "ran": TestStarting
      test "ran": TestSucceeded
      scope "Open": ScopeOpened
      test "in progress": TestStarting
      suite "PartlyRunSpec": SuiteAborted(throwable: java.lang.RuntimeException "database unreachable")
      run ended completed
      """

    Scenario("A test that had not started when its suite aborted shows `*** NOT RUN ***`, in red") {
      Given("an event log of a suite that aborted before a test whose label has no leading `- ` started")
      When("the library consolidates it")
      val output = outputAssembledFrom(abortedPartway)

      Then("the test's line is its label and `*** NOT RUN ***`, in red")
      output.unindentedTreeLines should contain("{red}never reached *** NOT RUN ***{reset}")
    }

    Scenario("A test open when its suite aborted shows `*** ABORTED ***`, in red") {
      Given("an event log of a suite that aborted while a test was running")
      When("the library consolidates it")
      val output = outputAssembledFrom(abortedPartway)

      Then("the test's line is its label and `*** ABORTED ***`, in red")
      output.unindentedTreeLines should contain("{red}- in progress *** ABORTED ***{reset}")
    }

    Scenario("A scope that had not opened when its suite aborted shows its label and `*** NOT RUN ***`, in red") {
      Given("an event log of a suite that aborted before a scope opened")
      When("the library consolidates it")
      val output = outputAssembledFrom(abortedPartway)

      Then("the scope's line is its label and `*** NOT RUN ***`, in red")
      output.unindentedTreeLines should contain("{red}Never opened *** NOT RUN ***{reset}")
    }

    Scenario("A scope open when its suite aborted shows its label and `*** ABORTED ***`, in red") {
      Given("an event log of a suite that aborted while a scope was open")
      When("the library consolidates it")
      val output = outputAssembledFrom(abortedPartway)

      Then("the scope's line is its label and `*** ABORTED ***`, in red")
      output.unindentedTreeLines should contain("{red}Open *** ABORTED ***{reset}")
    }

    Scenario("A test that completed before its suite aborted keeps its own outcome") {
      Given("an event log of a suite that aborted after one test succeeded")
      When("the library consolidates it")
      val output = outputAssembledFrom(abortedPartway)

      Then("the test's line is its label, in green")
      output.unindentedTreeLines should contain("{green}- ran{reset}")
    }
  }

  Feature("No line shows an outcome rolled up from the nodes below it") {

    Scenario("A failed test leaves its scope, suite and label without a suffix") {
      Given("an event log of a scope holding a test that failed and one that succeeded")
      val suite = suiteNode("FailingFunSpec")(
        scopeNode("A Stack")(
          testNode("is empty", endedByFailure("""TestFailed(throwable: java.lang.IllegalStateException "not empty")""")),
          testNode("pops", BuiltExecution.succeeded)
        )
      )

      When("the library consolidates it")
      val output = outputOfRunHolding(suite)

      Then("the label's, the suite's and the scope's lines carry no suffix, and only the test's line shows `*** FAILED ***`")
      output should showLines(
        """FailingFunSpec:
          |  A Stack
          |    - is empty *** FAILED ***
          |    - pops""".stripExpectedMargin
      )
      output.plainTreeLines.count(_.contains("*** FAILED ***")) shouldBe 1
    }
  }

  Feature("Each line of a multi-line label sits at its first line's depth") {

    Scenario("A scope open when its suite aborted shows each line of its label at the scope's depth") {
      Given("an event log of a suite that aborted while a scope whose label holds two lines was open")
      val suite = abortedSpecWithTwoLineScopeOpen

      When("the library consolidates it")
      val output = outputOfRunHolding(suite)

      Then("each line of the scope's label sits at the scope's depth")
      output.plainTree should include("\n    A calculator\n    in base 2")
    }
  }

  Feature("Each line of a multi-line label takes its first line's colour") {

    Scenario("A test that succeeded shows each line of its label in green") {
      Given("an event log of a succeeding test whose label holds two lines")
      val node = addsEndedAs(NodeOutcome.Succeeded).copy(label = "- adds\nand carries")

      When("the library consolidates it")
      val output = outputOfOutcomeSpecHolding(node)

      Then("each line of the test's label is green, coloured on its own")
      output.unindentedTreeLines should contain allOf ("{green}- adds{reset}", "{green}and carries{reset}")
    }

    Scenario("A scope open when its suite aborted shows each line of its label in red") {
      Given("an event log of a suite that aborted while a scope whose label holds two lines was open")
      val suite = abortedSpecWithTwoLineScopeOpen

      When("the library consolidates it")
      val output = outputOfRunHolding(suite)

      Then("each line of the scope's label is red")
      output.unindentedTreeLines should contain("{red}A calculator{reset}")
      atLeast(1, output.unindentedTreeLines) should startWith("{red}in base 2")
    }
  }

  Feature("A test marked ignored") {

    Scenario("A marked test with no execution, in a suite that completed, shows as ignored rather than 'not run'") {
      Given("an event log of a suite that completes without running a test it marks ignored or a test it does not mark")
      val eventLog =
        """
        run started
        structure
          suite "StackFunSuite", class "samples.StackFunSuite"
            test "is empty", label "- is empty"
            test "peeks", label "- peeks", ignored
            test "pops", label "- pops"
        suite "StackFunSuite": SuiteStarting
        test "is empty": TestStarting
        test "is empty": TestSucceeded
        suite "StackFunSuite": SuiteCompleted
        run ended completed
        """

      When("the library consolidates it")
      val output = outputAssembledFrom(eventLog)

      Then("the marked test shows `!!! IGNORED !!!` in yellow, and the unmarked one `*** NOT RUN ***` in red")
      output.unindentedTreeLines should contain allOf ("{yellow}- peeks !!! IGNORED !!!{reset}", "{red}- pops *** NOT RUN ***{reset}")

      And("the summary line counts the marked test as ignored, and the unmarked one as expected and not run")
      output.plainSummaryLineParts should contain allOf ("ignored 1", "Tests: 1 of 2 run")
    }

    Scenario("The count line of a suite that did not start leaves its marked test out") {
      Given("an event log of a suite that does not start, holding a test it marks ignored and one it does not")
      val stackFunSuite = suiteNode("StackFunSuite")(testNode("is empty", BuiltExecution.succeeded))

      When("the library consolidates it")
      val output = outputOfRunHolding(heapFunSuiteThatDidNotStart, stackFunSuite)

      Then("the suite is not run, and its count line counts only the unmarked test")
      output.plainSubtreeAt("HeapFunSuite:") shouldBe
        """HeapFunSuite:
          |  samples.HeapFunSuite *** NOT RUN ***
          |  (1 test not run)""".stripExpectedMargin

      And("the summary line counts the marked test as ignored, though its suite did not start")
      output.plainSummaryLineParts should contain("ignored 1")
    }

    Scenario("A suite that did not start, whose only test is marked ignored, shows no count line") {
      Given("an event log of a suite that does not start, holding only a test it marks ignored")
      val suite = suiteNode("HeapFunSuite", BuiltExecution.notRun)(
        testNode("merges", BuiltExecution.ignored).copy(ignored = true)
      )

      When("the library consolidates it")
      val output = outputOfRunHolding(suite)

      Then("the suite is not run, with nothing below it to count")
      output.plainSubtreeAt("HeapFunSuite:") shouldBe
        """HeapFunSuite:
          |  samples.HeapFunSuite *** NOT RUN ***""".stripExpectedMargin
    }

    Scenario("A test that sends `TestIgnored` is ignored although no structure marks it ignored") {
      Given("an event log of a suite that sends `TestIgnored` for a test it does not mark ignored")
      val eventLog =
        """
        run started
        structure
          suite "StackFunSuite", class "samples.StackFunSuite"
            test "is empty", label "- is empty"
            test "peeks", label "- peeks"
        suite "StackFunSuite": SuiteStarting
        test "is empty": TestStarting
        test "is empty": TestSucceeded
        test "peeks": TestIgnored
        suite "StackFunSuite": SuiteCompleted
        run ended completed
        """

      When("the library consolidates it")
      val output = outputAssembledFrom(eventLog)

      Then("the test shows `!!! IGNORED !!!`, in yellow")
      output.unindentedTreeLines should contain("{yellow}- peeks !!! IGNORED !!!{reset}")

      And("the summary line counts the test as ignored")
      output.plainSummaryLineParts should contain("ignored 1")
    }

    Scenario("A marked test that succeeded shows its execution's outcome") {
      Given("an event log of a suite running a test it marks ignored, which succeeds")
      val eventLog =
        """
        run started
        structure
          suite "StackFunSuite", class "samples.StackFunSuite"
            test "peeks", label "- peeks", ignored
        suite "StackFunSuite": SuiteStarting
        test "peeks": TestStarting
        test "peeks": TestSucceeded
        suite "StackFunSuite": SuiteCompleted
        run ended completed
        """

      When("the library consolidates it")
      val output = outputAssembledFrom(eventLog)

      Then("the test's line is its label alone, in green")
      output.unindentedTreeLines should contain("{green}- peeks{reset}")

      And("the summary line counts the test as succeeded, not as ignored")
      output.plainSummaryLineParts should contain allOf ("succeeded 1", "ignored 0")
    }
  }
}
