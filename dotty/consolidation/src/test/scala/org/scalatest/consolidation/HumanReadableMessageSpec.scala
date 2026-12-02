package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableMessageSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private def succeededTestSending(messages: String*): BuiltNode.Test =
    testNode("is empty", BuiltExecution.succeeded.withMessages(messages.map(providedMessage)*))

  private def outputOfStackFunSuiteHolding(test: BuiltNode.Test): ColourMarkedOutput = outputOfRunHolding(suiteNode("StackFunSuite")(test))

  Feature("Messages sit under the node they attach to, each marked with its kind") {

    Scenario("A test's messages sit under it in the order the run reported them: info, note and markup in green, alerts in yellow") {
      Given("an event log of a test that sends an info, a note, an alert and a markup message, then succeeds")
      val test = succeededTestSending(
        """InfoProvided(message: "checked size")""",
        """NoteProvided(message: "a note")""",
        """AlertProvided(message: "an alert")""",
        """MarkupProvided(text: "*markup*")"""
      )

      When("the library consolidates it")
      val output = outputOfStackFunSuiteHolding(test)

      Then("each message sits under the test's line, marked with its kind")
      output.plainSubtreeAt("- is empty") shouldBe
        """- is empty
          |  [info] checked size
          |  [note] a note
          |  [alert] an alert
          |  [markup] *markup*""".stripExpectedMargin
    }

    Scenario("Each line of a multi-line message sits where its first line does, whichever line break separates them") {
      Given("an event log of a test whose info holds three lines, separated by a CRLF and an LF")
      val test = succeededTestSending("""InfoProvided(message: "checked size\r\nand order\nand contents")""")

      When("the library consolidates it")
      val output = outputOfStackFunSuiteHolding(test)

      Then("each line of the info sits under the test's line, with no carriage return left in it")
      output should showLines(
        """- is empty
          |  [info] checked size
          |  and order
          |  and contents""".stripExpectedMargin
      )
      all(output.plainTreeLines) should not include "\r"
    }

    Scenario("A message's throwable sits under the message, with its cause") {
      Given("an event log of a test whose info carries a throwable with a cause")
      val test = succeededTestSending(
        """InfoProvided(message: "checked size", throwable: java.lang.IllegalStateException "size unknown" caused by java.io.IOException "closed")"""
      )

      When("the library consolidates it")
      val output = outputOfStackFunSuiteHolding(test)

      Then("the throwable's first line and its `Cause:` line sit under the info, each with its frame lines under it")
      output should showLines(
        """[info] checked size
          |  java.lang.IllegalStateException: size unknown
          |    ...
          |  Cause: java.io.IOException: closed
          |    ...""".stripExpectedMargin
      )
    }

    Scenario("A failed test's messages follow its failure, though they arrived before it") {
      Given("an event log of a test that sends an info, a note and an alert, then fails")
      val messages = Vector("""InfoProvided(message: "checked")""", """NoteProvided(message: "a note")""", """AlertProvided(message: "an alert")""")
      val failedTest = endedByFailure("""TestFailed(throwable: java.lang.IllegalStateException "not empty")""").withMessages(messages.map(providedMessage)*)
      val suite = suiteNode("StackFlatSpec")(scopeNode("A Stack")(labelledTestNode("have size 0", "- must have size 0", failedTest)))

      When("the library consolidates it")
      val output = outputOfRunHolding(suite)

      Then("the failure's lines sit under the test's line, then its messages")
      output.plainSubtreeAt("- must have size 0 *** FAILED ***") shouldBe
        """- must have size 0 *** FAILED ***
          |  java.lang.IllegalStateException: not empty
          |    ...
          |  [info] checked
          |  [note] a note
          |  [alert] an alert""".stripExpectedMargin
    }
  }

  Feature("A suite's or scope's message sits after the last of the node's children that started before the run reported it, and before the next child") {

    Scenario("A scope's message sits after the children that had started before the run reported it, and before the next") {
      Given("an event log of a scope whose info arrives after its first test and before its nested scope opens")
      val eventLog =
        """
        run started
        structure
          suite "ScopeInfoFunSpec", class "samples.ScopeInfoFunSpec"
            scope "A Stack", label "A Stack"
              test "is empty", label "- is empty"
              scope "when full", label "when full"
                test "pops", label "- pops"
        suite "ScopeInfoFunSpec": SuiteStarting
        scope "A Stack": ScopeOpened
        test "is empty": TestStarting
        test "is empty": TestSucceeded
        scope "A Stack": InfoProvided(message: "an info in a scope")
        scope "when full": ScopeOpened
        test "pops": TestStarting
        test "pops": TestSucceeded
        scope "when full": ScopeClosed
        scope "A Stack": ScopeClosed
        suite "ScopeInfoFunSpec": SuiteCompleted
        run ended completed
        """

      When("the library consolidates it")
      val output = outputAssembledFrom(eventLog)

      Then("the info sits under the scope's line, between its test and its nested scope")
      output should showLines(
        """A Stack
          |  - is empty
          |  [info] an info in a scope
          |  when full""".stripExpectedMargin
      )
    }

    Scenario("A suite's messages sit under its name line, each after the children that had started before the run reported it") {
      Given("an event log of a suite that sends a message before its first test, two after it, and one after its nested suite")
      val eventLog =
        """
        run started
        structure
          suite "OuterSpec", class "samples.OuterSpec"
            test "first", label "- first"
            test "second", label "- second"
            suite "InnerSpec", class "samples.InnerSpec"
              test "inner", label "- inner"
        suite "OuterSpec": SuiteStarting
        suite "OuterSpec": InfoProvided(message: "before any test")
        test "first": TestStarting
        test "first": TestSucceeded
        suite "OuterSpec": NoteProvided(message: "after the first test")
        suite "OuterSpec": AlertProvided(message: "still after the first test")
        test "second": TestStarting
        test "second": TestSucceeded
        suite "InnerSpec": SuiteStarting
        test "inner": TestStarting
        test "inner": TestSucceeded
        suite "InnerSpec": SuiteCompleted
        suite "OuterSpec": MarkupProvided(text: "after the nested suite")
        suite "OuterSpec": SuiteCompleted
        run ended completed
        """

      When("the library consolidates it")
      val output = outputAssembledFrom(eventLog)

      Then("each message sits under the suite's name line, placed by the children that had started, in the order the run reported them")
      output should showLines(
        """OuterSpec:
          |  [info] before any test
          |  - first
          |  [note] after the first test
          |  [alert] still after the first test
          |  - second
          |  InnerSpec:
          |  [markup] after the nested suite""".stripExpectedMargin
      )
    }

    Scenario("A message sits after the last started child in declared order, though the children started out of that order") {
      Given("an event log of a suite whose second test runs before its first, then sends an info")
      val eventLog =
        """
        run started
        structure
          suite "RandomOrderSpec", class "samples.RandomOrderSpec"
            test "first", label "- first"
            test "second", label "- second"
            test "third", label "- third"
        suite "RandomOrderSpec": SuiteStarting
        test "second": TestStarting
        test "second": TestSucceeded
        suite "RandomOrderSpec": InfoProvided(message: "after the second test")
        test "first": TestStarting
        test "first": TestSucceeded
        test "third": TestStarting
        test "third": TestSucceeded
        suite "RandomOrderSpec": SuiteCompleted
        run ended completed
        """

      When("the library consolidates it")
      val output = outputAssembledFrom(eventLog)

      Then("the info sits after the second test and before the third")
      output should showLines(
        """- second
          |[info] after the second test
          |- third""".stripExpectedMargin
      )
    }
  }

  Feature("A test's messages sit among the suites it ran") {

    Scenario("A test's message sits after the last suite that started before the run reported the message, and before the next, below its failure") {
      Given("an event log of a test that sends an info, runs a helper suite, sends another info, then fails")
      val eventLog =
        """
        run started
        structure
          suite "OuterSuite", class "samples.OuterSuite"
            test "uses a helper", label "- uses a helper"
        suite "OuterSuite": SuiteStarting
        test "uses a helper": TestStarting
        test "uses a helper": InfoProvided(message: "before")
        structure under test "uses a helper"
          suite "HelperSuite", class "samples.HelperSuite"
            test "helps", label "- helps"
        test "helps": TestStarting
        test "helps": TestSucceeded
        test "uses a helper": InfoProvided(message: "after")
        test "uses a helper": TestFailed(throwable: java.lang.IllegalStateException "not helped")
        suite "OuterSuite": SuiteCompleted
        run ended completed
        """

      When("the library consolidates it")
      val output = outputAssembledFrom(eventLog)

      Then("the failure's lines come first, then the info sent before the helper suite, the suite, and the info sent after it")
      output should showLines(
        """- uses a helper *** FAILED ***
          |  java.lang.IllegalStateException: not helped
          |    ...
          |  [info] before
          |  HelperSuite:
          |    - helps
          |  [info] after""".stripExpectedMargin
      )
    }
  }
}
