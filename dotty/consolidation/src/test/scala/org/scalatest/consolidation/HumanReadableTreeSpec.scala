package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableTreeSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  Feature("The tree of the consolidation library's human-readable output") {

    Scenario("Nested suites sit under the suite that nests them") {
      Given("an event log of a suite nesting two suites, each with one test that succeeds")
      val eventLog =
        """
        run started
        structure
          suite "OuterSuites", class "samples.OuterSuites"
            suite "Inner1Suite", class "samples.Inner1Suite"
              test "inner one", label "- inner one"
            suite "Inner2Suite", class "samples.Inner2Suite"
              test "inner two", label "- inner two"
        suite "OuterSuites": SuiteStarting
        suite "Inner1Suite": SuiteStarting
        test "inner one": TestStarting
        test "inner one": TestSucceeded
        suite "Inner1Suite": SuiteCompleted
        suite "Inner2Suite": SuiteStarting
        test "inner two": TestStarting
        test "inner two": TestSucceeded
        suite "Inner2Suite": SuiteCompleted
        suite "OuterSuites": SuiteCompleted
        run ended completed
        """

      When("the library consolidates it")
      val output = outputOfRunFrom(eventLog)

      Then("each nested suite and its test sit under the suite that nests it, and every suite sits under the module's line")
      output.plainTree shouldBe
        """[core.test]
          |  OuterSuites:
          |    Inner1Suite:
          |      - inner one
          |    Inner2Suite:
          |      - inner two""".stripExpectedMargin
    }

    Scenario("A suite a test ran sits under the test's line") {
      Given("an event log of a test that ran a helper suite, followed by a test that ran none")
      val eventLog =
        """
        run started
        structure
          suite "OuterSuite", class "samples.OuterSuite"
            test "uses a helper", label "- uses a helper"
            test "stands alone", label "- stands alone"
        suite "OuterSuite": SuiteStarting
        test "uses a helper": TestStarting
        structure under test "uses a helper"
          suite "HelperSuite", class "samples.HelperSuite"
            test "helps", label "- helps"
        suite "HelperSuite": SuiteStarting
        test "helps": TestStarting
        test "helps": TestSucceeded
        suite "HelperSuite": SuiteCompleted
        test "uses a helper": TestSucceeded
        test "stands alone": TestStarting
        test "stands alone": TestSucceeded
        suite "OuterSuite": SuiteCompleted
        run ended completed
        """

      When("the library consolidates it")
      val output = outputOfRunFrom(eventLog)

      Then("the helper suite's name line sits under the line of the test that ran it, with its test under it")
      output should showLines(
        """- uses a helper
          |  HelperSuite:
          |    - helps""".stripExpectedMargin
      )
    }

    Scenario("A scope's or test's line shows its label, with or without a leading `- `, never its name") {
      Given("an event log of a WordSpec and a FeatureSpec, whose labels differ from their names")
      val setWordSpec = suiteNode("SetWordSpec")(
        scopeNode("A Set")(
          scopeNode("empty")(labelledTestNode("have size 0", "- should have size 0", BuiltExecution.succeeded)).copy(label = "when empty")
        )
      )
      val shopFeatureSpec = suiteNode("ShopFeatureSpec")(
        scopeNode("Checkout")(labelledTestNode("paying by card", "Scenario: paying by card", BuiltExecution.succeeded)).copy(label = "Feature: Checkout")
      )

      When("the library consolidates it")
      val output = outputOfRunHolding(setWordSpec, shopFeatureSpec)

      Then("each scope and test shows its label")
      output should showLines(
        """A Set
          |  when empty
          |    - should have size 0""".stripExpectedMargin
      )
      output should showLines(
        """Feature: Checkout
          |  Scenario: paying by card""".stripExpectedMargin
      )
    }

    Scenario("A module's line heads its suites, unindented and in cyan") {
      Given("an event log of one suite whose one property succeeds")
      val suite = suiteNode("SqrtPropSpec")(testNode("sqrt of a square is the root", BuiltExecution.succeeded))

      When("the library consolidates it as a run of the module `core.test`")
      val output = outputOfRunHolding(suite)

      Then("the first line is the module's line, with the suite under it")
      output.plainTreeLines.headOption shouldBe Some("[core.test]")
      output should showLines(
        """[core.test]
          |  SqrtPropSpec:""".stripExpectedMargin
      )
    }
  }

  Feature("Nodes that share a name") {

    Scenario("Two top-level suites that share a name are not merged, and appear in the order they started") {
      Given("an event log of two suites of one name and different classes, the suite registered second starting first")
      val eventLog =
        """
        run started
        structure
          suite "SameSuite", class "a.SameSuite"
            test "in a", label "- in a"
        structure
          suite "SameSuite", class "b.SameSuite"
            test "in b", label "- in b"
        suite "SameSuite" #2: SuiteStarting
        test "in b": TestStarting
        test "in b": TestSucceeded
        suite "SameSuite" #2: SuiteCompleted
        suite "SameSuite" #1: SuiteStarting
        test "in a": TestStarting
        test "in a": TestSucceeded
        suite "SameSuite" #1: SuiteCompleted
        run ended completed
        """

      When("the library consolidates it")
      val output = outputOfRunFrom(eventLog)

      Then("the suite that started first comes first, each with its own test")
      output should showLines(
        """SameSuite:
          |  - in b
          |SameSuite:
          |  - in a""".stripExpectedMargin
      )
    }
  }
}
