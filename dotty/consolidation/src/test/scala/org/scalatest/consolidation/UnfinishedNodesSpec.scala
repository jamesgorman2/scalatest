package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.compatible.Assertion
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.consolidation.testresults.state.NodeResultState.NotRunReason
import org.scalatest.consolidation.testresults.state.RunResultStateBuilder
import org.scalatest.consolidation.testresults.state.StateBuilders
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class UnfinishedNodesSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with StateBuilders {

  private type Ending = (ConsolidatedTestResultStateBuilder, RunResultStateBuilder) => Unit

  /** What happens to a run after the events that a scenario gives it: the run's further events, then how it ends. */
  private final case class Happening(description: String, events: String*)(val ending: Ending)

  private val workerWritesItsResult: Ending = (_, run) => {
    run.workerEnded(wroteResult = true)
    run.end()
  }

  private val workerDies: Ending = (_, run) => {
    run.workerEnded(wroteResult = false)
    run.end()
  }

  private val scalatestTestEnds: Ending = (consolidation, _) => consolidation.end()

  private val ledgerSuiteStarts: String =
    """|structure
       |  suite "LedgerSuite", class "samples.LedgerSuite"
       |    test "opens", label "- opens"
       |    test "exits", label "- exits"
       |    test "closes", label "- closes"
       |    scope "at the end of the year", label "at the end of the year"
       |      test "archives", label "- archives"
       |    suite "AuditSuite", class "samples.AuditSuite"
       |      test "audits", label "- audits"
       |suite "LedgerSuite": SuiteStarting"""

  private val opensSucceeds: String =
    """|test "opens": TestStarting
       |test "opens": TestSucceeded"""

  private val exitsStarts: String = """test "exits": TestStarting"""

  private val ledgerSuiteCompletes: String = """suite "LedgerSuite": SuiteCompleted"""

  private val ledgerSuiteAborts: String = """suite "LedgerSuite": SuiteAborted(message: "database unreachable")"""

  private val invoiceSuiteStarts: String =
    """|structure
       |  suite "InvoiceSuite", class "samples.InvoiceSuite"
       |    test "sends", label "- sends"
       |suite "InvoiceSuite": SuiteStarting
       |test "sends": TestStarting"""

  private val invoiceSuiteCompletes: String =
    """|test "sends": TestSucceeded
       |suite "InvoiceSuite": SuiteCompleted"""

  private val runStops: String =
    """|run: RunStopped
       |run ended stopped"""

  private val processDies: Happening = Happening("the process of its run dies")(workerDies)

  private def stateAfter(givenEvents: String*)(happening: Happening): ConsolidatedTestResultState = {
    val consolidation = started()
    val run = runOfCoreGiven(consolidation, (givenEvents ++ happening.events)*)
    happening.ending(consolidation, run)
    consolidation.state
  }

  private def shouldBeIncomplete(state: ConsolidatedTestResultState, name: String): Assertion =
    state.nodeNamed(name).outcome shouldBe Some(NodeResultState.Aborted(AbortCause.Incomplete))

  private def shouldNotHaveRun(state: ConsolidatedTestResultState, name: String, reason: NotRunReason): Assertion =
    state.nodeNamed(name).outcome shouldBe Some(NodeResultState.NotRun(reason))

  Feature("Outcomes of what a run did not finish") {

    Rule("What ran without a reported end is incomplete") {

      Seq(
        processDies,
        Happening("`LedgerSuite` aborts", ledgerSuiteAborts, runCompletes)(workerWritesItsResult),
        Happening("its run completes", ledgerSuiteCompletes, runCompletes)(workerWritesItsResult),
        Happening("`scalatest/test` ends before its run")(scalatestTestEnds)
      ).foreach { happening =>
        Scenario(s"A test without a reported end is aborted with the reason incomplete: ${happening.description}") {
          Given("the test \"exits\" of `LedgerSuite` is running")
          val givenEvents = Seq(ledgerSuiteStarts, exitsStarts)

          When(happening.description)
          val state = stateAfter(givenEvents*)(happening)

          Then("the consolidated output should show \"exits\" as aborted, with the reason incomplete")
          shouldBeIncomplete(state, "exits")
        }
      }

      Seq("the scope \"at the end of the year\"" -> "at the end of the year", "the suite `LedgerSuite`" -> "LedgerSuite").foreach { (node, name) =>
        Scenario(s"What contains a running test is incomplete after the process dies: $node") {
          Given("`LedgerSuite` is running a test in its scope \"at the end of the year\"")
          val givenEvents = Seq(ledgerSuiteStarts, """scope "at the end of the year": ScopeOpened""", """test "archives": TestStarting""")

          When(processDies.description)
          val state = stateAfter(givenEvents*)(processDies)

          Then(s"the consolidated output should show $node as aborted, with the reason incomplete")
          shouldBeIncomplete(state, name)
        }
      }

      Scenario("A suite whose `run` method was called directly is incomplete") {
        Given("a test of `LedgerSuite` called the `run` method of the suite `AuditSuite` directly")
        val auditSuiteIsRunDirectly =
          """|structure
             |  suite "LedgerSuite", class "samples.LedgerSuite"
             |    test "is audited", label "- is audited"
             |suite "LedgerSuite": SuiteStarting
             |test "is audited": TestStarting
             |structure under test "is audited"
             |  suite "AuditSuite", class "samples.AuditSuite"
             |    test "audits", label "- audits""""

        And("a test of `AuditSuite` ran")
        val auditsSucceeds =
          """|test "audits": TestStarting
             |test "audits": TestSucceeded
             |test "is audited": TestSucceeded"""

        When("the run completes")
        val state = stateAfter(auditSuiteIsRunDirectly, auditsSucceeds)(Happening("the run completes", ledgerSuiteCompletes, runCompletes)(workerWritesItsResult))

        Then("the consolidated output should show `AuditSuite` as aborted, with the reason incomplete")
        shouldBeIncomplete(state, "AuditSuite")
      }

      Scenario("A suite that reports that it aborted keeps its own error") {
        Given("the test \"overflows\" of `LedgerSuite` is running")
        val overflowsIsRunning =
          """|structure
             |  suite "LedgerSuite", class "samples.LedgerSuite"
             |    test "overflows", label "- overflows"
             |suite "LedgerSuite": SuiteStarting
             |test "overflows": TestStarting"""

        When("`LedgerSuite` aborts with a `StackOverflowError`")
        val abortsWithItsError = Happening(
          "`LedgerSuite` aborts with a `StackOverflowError`",
          """suite "LedgerSuite": SuiteAborted(throwable: java.lang.StackOverflowError null)""",
          runCompletes
        )(workerWritesItsResult)
        val outcome = stateAfter(overflowsIsRunning)(abortsWithItsError).nodeNamed("LedgerSuite").outcome

        Then("the consolidated output should show `LedgerSuite` as aborted with the `StackOverflowError`")
        outcome.collect { case NodeResultState.Aborted(AbortCause.Reported(_, Some(throwable))) => throwable.className } shouldBe
          Some("java.lang.StackOverflowError")

        But("the consolidated output should not give `LedgerSuite` the reason incomplete")
        outcome should not be Some(NodeResultState.Aborted(AbortCause.Incomplete))
      }
    }

    Rule("What a failure or a stop kept from starting is not run") {

      Seq(
        "the test \"closes\"" -> "closes",
        "the scope \"at the end of the year\"" -> "at the end of the year",
        "the nested suite `AuditSuite`" -> "AuditSuite"
      ).foreach { (node, name) =>
        Scenario(s"What had not started when the process died is shown as not run: $node") {
          Given("the test \"exits\" of `LedgerSuite` is running")
          val givenEvents = Seq(ledgerSuiteStarts, exitsStarts)

          And(s"$node of `LedgerSuite` has not started")

          When(processDies.description)
          val state = stateAfter(givenEvents*)(processDies)

          Then(s"the consolidated output should show $node as not run, with the reason could not start")
          shouldNotHaveRun(state, name, NotRunReason.CouldNotStart)

          But(s"the consolidated output should not show $node as failed")
          state.nodeNamed(name).failed shouldBe false
        }
      }

      Seq(
        Happening("`LedgerSuite` aborts in `beforeAll`", ledgerSuiteAborts, runCompletes)(workerWritesItsResult),
        Happening("the run of `LedgerSuite` aborts", "run: RunAborted", "run ended aborted")(workerWritesItsResult),
        Happening("`scalatest/test` ends before the run of `LedgerSuite`")(scalatestTestEnds)
      ).foreach { failure =>
        Scenario(s"A test that a failure kept from starting is shown with the reason could not start: ${failure.description}") {
          Given("the test \"closes\" of `LedgerSuite` has not started")
          val givenEvents = Seq(ledgerSuiteStarts)

          When(failure.description)
          val state = stateAfter(givenEvents*)(failure)

          Then("the consolidated output should show \"closes\" as not run, with the reason could not start")
          shouldNotHaveRun(state, "closes", NotRunReason.CouldNotStart)
        }
      }

      Scenario("A test that a stopped run left is shown with the reason run stopped") {
        Given("`LedgerSuite` has asked its run to stop after the test \"opens\"")
        // The log does not record the request. The suite reports that it completed, and then the run reports that it stopped.
        val givenEvents = Seq(ledgerSuiteStarts, opensSucceeds, ledgerSuiteCompletes)

        And("the test \"closes\" of `LedgerSuite` has not started")

        When("the run stops")
        val state = stateAfter(givenEvents*)(Happening("the run stops", runStops)(workerWritesItsResult))

        Then("the consolidated output should show \"closes\" as not run, with the reason run stopped")
        shouldNotHaveRun(state, "closes", NotRunReason.RunStopped)

        But("the consolidated output should not show \"closes\" as failed")
        state.nodeNamed("closes").failed shouldBe false
      }
    }

    Rule("What a suite skipped is a failure") {

      Seq(
        Happening("the process of the run dies during `InvoiceSuite`", invoiceSuiteStarts)(workerDies),
        Happening("`InvoiceSuite` stops the run", invoiceSuiteStarts, invoiceSuiteCompletes, runStops)(workerWritesItsResult),
        Happening("the test worker dies after the run completes", invoiceSuiteStarts, invoiceSuiteCompletes, runCompletes)(workerDies)
      ).foreach { happening =>
        Scenario(s"A test that its own suite skipped is aborted, whatever happens to its run later: ${happening.description}") {
          Given("`LedgerSuite` has completed without running its test \"closes\"")
          val givenEvents = Seq(ledgerSuiteStarts, opensSucceeds, ledgerSuiteCompletes)

          When(happening.description)
          val state = stateAfter(givenEvents*)(happening)

          Then("the consolidated output should show \"closes\" as aborted, with the reason not run")
          state.nodeNamed("closes").outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NotRun))
        }
      }
    }
  }
}
