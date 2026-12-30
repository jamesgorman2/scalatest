package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableOutcomeSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with UnfinishedLedgerRuns {

  private def outputOfOutcomeSpecHolding(node: BuiltNode): ColourMarkedOutput = outputOfRunHolding(suiteNode("OutcomeSpec")(node))

  private val addsSucceeded: BuiltNode.Test = testNode("adds", BuiltExecution.succeeded)

  private val heapFunSuiteThatDidNotStart: BuiltNode.Suite =
    suiteNode("HeapFunSuite", BuiltExecution.notRun)(
      testNode("sifts", BuiltExecution.notRun),
      testNode("merges", BuiltExecution.ignored)
    )

  Feature("A scope's or test's line: its label, then its outcome's suffix") {

    Scenario("A test that succeeded shows its label alone, in green") {
      Given("an event log of a test that succeeded")
      val node = addsSucceeded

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
      Given("an event log of a test its structure marks ignored, whose label has no leading `- `")
      val node = testNode("adds", BuiltExecution.ignored).copy(label = "Scenario: adds")

      When("the library consolidates it")
      val output = outputOfOutcomeSpecHolding(node)

      Then("the test's line is its label and `!!! IGNORED !!!`, in yellow")
      output.unindentedTreeLines should contain("{yellow}Scenario: adds !!! IGNORED !!!{reset}")
    }

    Scenario("A test that is pending shows `(pending)`, in yellow") {
      Given("an event log of a pending test")
      val node = testNode("adds", BuiltExecution.pending)

      When("the library consolidates it")
      val output = outputOfOutcomeSpecHolding(node)

      Then("the test's line is its label and `(pending)`, in yellow")
      output.unindentedTreeLines should contain("{yellow}- adds (pending){reset}")
    }

    Scenario("A test that was canceled shows `!!! CANCELED !!!`") {
      Given("an event log of a canceled test")
      val node = testNode("adds", endedByFailure("TestCanceled"))

      When("the library consolidates it")
      val output = outputOfOutcomeSpecHolding(node)

      Then("the test's line is its label and `!!! CANCELED !!!`")
      output.plainTreeLines.map(_.trim) should contain("- adds !!! CANCELED !!!")
    }

    Scenario("A scope with no outcome shows its label alone, in green") {
      Given("an event log of a scope that opened and closed around a test")
      val node = scopeNode("A calculator")(addsSucceeded)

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
      suite "PartlyRunSpec": SuiteStarting
      test "ran": TestStarting
      test "ran": TestSucceeded
      scope "Open": ScopeOpened
      test "in progress": TestStarting
      suite "PartlyRunSpec": SuiteAborted(throwable: java.lang.RuntimeException "database unreachable")
      run ended completed
      """

    Scenario("A test open when its suite aborted shows `*** ABORTED *** (incomplete)`, in red") {
      Given("an event log of a suite that aborted while a test was running")
      When("the library consolidates it")
      val output = outputOfRunFrom(abortedPartway)

      Then("the test's line is its label and `*** ABORTED *** (incomplete)`, in red")
      output.unindentedTreeLines should contain("{red}- in progress *** ABORTED *** (incomplete){reset}")
    }

    Scenario("A scope that had not opened when its suite aborted shows `*** NOT RUN *** (could not start)`") {
      Given("an event log of a suite that aborted before a scope opened")
      When("the library consolidates it")
      val output = outputOfRunFrom(abortedPartway)

      Then("the scope's line is its label and `*** NOT RUN *** (could not start)`")
      output.plainTreeLines.map(_.trim) should contain("Never opened *** NOT RUN *** (could not start)")
    }

    Scenario("A scope open when its suite aborted shows `*** ABORTED *** (incomplete)`") {
      Given("an event log of a suite that aborted while a scope was open")
      When("the library consolidates it")
      val output = outputOfRunFrom(abortedPartway)

      Then("the scope's line is its label and `*** ABORTED *** (incomplete)`")
      output.plainTreeLines.map(_.trim) should contain("Open *** ABORTED *** (incomplete)")
    }
  }

  Feature("What did not complete in the human-readable output") {

    Seq("could not start" -> stateAfterTheProcessDied, "run stopped" -> stateAfterTheRunStopped).foreach { (reason, state) =>
      Scenario(s"A test that a failure or a stop kept from starting is orange: $reason") {
        Given("the test \"exits\" of `LedgerSuite` is aborted, with the reason incomplete")
        And(s"the test \"closes\" of `LedgerSuite` is not run, with the reason $reason")

        When("the consolidation writes the human-readable output in colour")
        val lines = humanReadableOutputOf(state).unindentedTreeLines

        Then("the line of \"closes\" should be orange")
        colourMarkerOf(lineHolding(lines, "- closes")) shouldBe Some("{orange}")

        But("the line of \"exits\" should be red")
        colourMarkerOf(lineHolding(lines, "- exits")) shouldBe Some("{red}")
      }
    }

    Seq(
      "the test class `InvoiceSuite`" -> "InvoiceSuite",
      "the nested suite `AuditSuite`" -> "AuditSuite",
      "the scope \"at the end of the year\"" -> "at the end of the year"
    ).foreach { (node, name) =>
      Scenario(s"Everything that could not start is orange: $node") {
        Given(s"$node is not run, with the reason could not start")
        val state = stateAfterTheProcessDied

        When("the consolidation writes the human-readable output in colour")
        val lines = humanReadableOutputOf(state).unindentedTreeLines

        Then(s"the line of $node should be orange")
        // A nested suite has a line for its name and a line for its outcome.
        lines.filter(_.contains(name)).map(colourMarkerOf).distinct shouldBe Vector(Some("{orange}"))
      }
    }

    Scenario("The count of the tests in a scope that could not start is orange") {
      Given("the scope \"at the end of the year\" is not run, with the reason could not start")
      val state = stateAfterTheProcessDied

      When("the consolidation writes the human-readable output in colour")
      val lines = humanReadableOutputOf(state).unindentedTreeLines

      Then("the line that counts the tests in the scope should be orange")
      colourMarkerOf(lineHolding(lines, "2 tests not run")) shouldBe Some("{orange}")
    }

    Seq(
      ("aborted", "incomplete", stateOfRuns(runWhoseProcessDied(suiteNode("LedgerSuite", BuiltExecution.unclosed)(testNode("closes", BuiltExecution.unclosed))))),
      ("not run", "could not start", stateAfterTheProcessDied),
      ("not run", "run stopped", stateAfterTheRunStopped)
    ).foreach { (outcome, reason, state) =>
      Scenario(s"The human-readable output gives the reason of what did not complete: $outcome, $reason") {
        Given(s"the test \"closes\" of `LedgerSuite` is $outcome, with the reason $reason")

        When("the consolidation writes the human-readable output")
        val line = lineHolding(humanReadableOutputOf(state).plainTreeLines, "- closes")

        Then(s"the line of \"closes\" should give the outcome $outcome")
        line should include(s"*** ${outcome.toUpperCase} ***")

        And(s"the line of \"closes\" should give the reason $reason")
        line should endWith(s"($reason)")
      }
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

  Feature("Each line of a multi-line label takes its first line's colour") {

    Scenario("A test that succeeded shows each line of its label in green") {
      Given("an event log of a succeeding test whose label holds two lines")
      val node = addsSucceeded.copy(label = "- adds\nand carries")

      When("the library consolidates it")
      val output = outputOfOutcomeSpecHolding(node)

      Then("the second line of the test's label is green, like its first, with its own colour codes")
      output.unindentedTreeLines should contain("{green}and carries{reset}")
    }

    Scenario("A scope open when its suite aborted shows each line of its label coloured like its first line") {
      Given("an event log of a suite that aborted while a scope whose label holds two lines was open")
      val suite = abortedSpecWithTwoLineScopeOpen

      When("the library consolidates it")
      val lines = outputOfRunHolding(suite).unindentedTreeLines

      Then("the second line of the scope's label is coloured like its first, with its own colour codes")
      val secondLineMarker = colourMarkerOf(lineHolding(lines, "in base 2"))
      secondLineMarker shouldBe defined
      secondLineMarker shouldBe colourMarkerOf(lineHolding(lines, "A calculator"))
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
      val output = outputOfRunFrom(eventLog)

      Then("the marked test shows `!!! IGNORED !!!` in yellow, and the unmarked one `*** NOT RUN ***` in red")
      output.unindentedTreeLines should contain allOf ("{yellow}- peeks !!! IGNORED !!!{reset}", "{red}- pops *** NOT RUN ***{reset}")

      And("the summary line counts the marked test as ignored, and the unmarked one as expected and not run")
      output.plainSummaryLineParts should contain allOf ("ignored 1", "Tests: 1 of 2 run")
    }

    Scenario("The count line of a suite that did not start leaves its marked test out") {
      Given("an event log of a suite that does not start, nested in a suite that completes, holding a test it marks ignored and one it does not")
      val collectionSuites = suiteNode("CollectionSuites")(heapFunSuiteThatDidNotStart)

      When("the library consolidates it")
      val output = outputOfRunHolding(collectionSuites)

      Then("the suite is not run, and its count line counts only the unmarked test")
      output.plainSubtreeAt("HeapFunSuite:") shouldBe
        """HeapFunSuite:
          |  samples.HeapFunSuite *** NOT RUN ***
          |  (1 test not run)""".stripExpectedMargin

      And("the summary line counts the marked test as ignored, though its suite did not start")
      output.plainSummaryLineParts should contain("ignored 1")
    }

    Scenario("A suite that did not start, whose only test is marked ignored, shows no count line") {
      Given("an event log of a suite that does not start, nested in a suite that completes, holding only a test it marks ignored")
      val suite = suiteNode("CollectionSuites")(
        suiteNode("HeapFunSuite", BuiltExecution.notRun)(testNode("merges", BuiltExecution.ignored))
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
      val output = outputOfRunFrom(eventLog)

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
      val output = outputOfRunFrom(eventLog)

      Then("the test's line is its label alone, in green")
      output.unindentedTreeLines should contain("{green}- peeks{reset}")

      And("the summary line counts the test as succeeded, not as ignored")
      output.plainSummaryLineParts should contain allOf ("succeeded 1", "ignored 0")
    }
  }
}
