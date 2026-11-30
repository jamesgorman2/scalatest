package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableCollapseSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private def abortedBy(message: String): BuiltExecution = endedByFailure(s"""SuiteAborted(throwable: java.lang.RuntimeException "$message")""")

  private def notRunTest(name: String, label: String): BuiltNode.Test = testNode(name, BuiltExecution.notRun).copy(label = label)

  Feature("An aborted node whose descendants never started shows them only as a count") {

    Scenario("The count line counts the suites, scopes and tests at every depth below the root") {
      Given("an event log of a suite that aborts before any of its 2 nested suites, 1 scope and 3 tests starts")
      val suite = suiteNode("BrokenFixtureSpec", abortedBy("database unreachable"))(
        scopeNode("A repo", BuiltExecution.notRun)(notRunTest("read", "- should read")),
        testNode("write", BuiltExecution.notRun),
        suiteNode("Inner1Spec", BuiltExecution.notRun)(testNode("inner", BuiltExecution.notRun)),
        suiteNode("Inner2Spec", BuiltExecution.notRun)()
      )

      When("the library consolidates it")
      val output = outputOfRunHolding(suite)

      Then("the suite shows its name and abort lines, then `(2 suites, 1 scope, 3 tests not run)`, and no line of a node below it")
      output.plainSubtreeAt("BrokenFixtureSpec:") shouldBe
        """BrokenFixtureSpec:
          |  samples.BrokenFixtureSpec *** ABORTED ***
          |    java.lang.RuntimeException: database unreachable
          |      ...
          |  (2 suites, 1 scope, 3 tests not run)""".stripExpectedMargin
    }

    Scenario("The count line adds `s` only where a kind's count is not 1") {
      Given("an event log of a suite that aborts before any of its 1 nested suite, 2 scopes and 1 test starts")
      val suite = suiteNode("BrokenCacheSpec", abortedBy("cache unreachable"))(
        scopeNode("A cache", BuiltExecution.notRun)(
          scopeNode("when cold", BuiltExecution.notRun)(notRunTest("misses", "- should miss"))
        ),
        suiteNode("InnerSpec", BuiltExecution.notRun)()
      )

      When("the library consolidates it")
      val output = outputOfRunHolding(suite)

      Then("the suite's count line is `(1 suite, 2 scopes, 1 test not run)`, in red, after the suite's abort lines")
      output should showLines(
        """samples.BrokenCacheSpec *** ABORTED ***
          |  java.lang.RuntimeException: cache unreachable
          |    ...
          |(1 suite, 2 scopes, 1 test not run)""".stripExpectedMargin
      )
      output.unindentedTreeLines should contain("{red}(1 suite, 2 scopes, 1 test not run){reset}")
    }

    Scenario("A collapsed root with nothing below it shows no count line") {
      Given("an event log of a suite with no scopes or tests that aborts")
      val suite = suiteNode("EmptySpec", abortedBy("database unreachable"))()

      When("the library consolidates it")
      val output = outputOfRunHolding(suite)

      Then("the suite shows its name and abort lines alone")
      output.plainSubtreeAt("EmptySpec:") shouldBe
        """EmptySpec:
          |  samples.EmptySpec *** ABORTED ***
          |    java.lang.RuntimeException: database unreachable
          |      ...""".stripExpectedMargin
    }

    Scenario("A scope open when its suite aborted, with no started children, collapses inside a suite that partly ran") {
      Given("an event log of a suite that aborts after its first test, while a scope is open whose tests never started")
      val openScope = BuiltExecution.endedAs(NodeOutcome.Aborted).withMessages(providedMessage("""InfoProvided(message: "connecting")"""))
      val suite = suiteNode("PartlyRunSpec", abortedBy("database unreachable"))(
        testNode("ran", BuiltExecution.endedAs(NodeOutcome.Succeeded)),
        scopeNode("A repo", openScope)(notRunTest("read", "- should read"))
      )

      When("the library consolidates it")
      val output = outputOfRunHolding(suite)

      Then("the scope shows its line, its message, then its count line, and no line of its test")
      output.plainSubtreeAt("A repo *** ABORTED ***") shouldBe
        """A repo *** ABORTED ***
          |  [info] connecting
          |  (1 test not run)""".stripExpectedMargin
    }

    Scenario("A node that started never collapses into its aborted ancestor") {
      Given("an event log of a suite that aborts while the first of its scope's two tests runs")
      val suite = suiteNode("MidTestSpec", abortedBy("database unreachable"))(
        scopeNode("A repo", BuiltExecution.endedAs(NodeOutcome.Aborted))(
          testNode("read", BuiltExecution.endedAs(NodeOutcome.Aborted)).copy(label = "- should read"),
          notRunTest("write", "- should write")
        )
      )

      When("the library consolidates it")
      val output = outputOfRunHolding(suite)

      Then("the scope and both tests show their own lines")
      output should showLines(
        """A repo *** ABORTED ***
          |  - should read *** ABORTED ***
          |  - should write *** NOT RUN ***""".stripExpectedMargin
      )
    }
  }
}
