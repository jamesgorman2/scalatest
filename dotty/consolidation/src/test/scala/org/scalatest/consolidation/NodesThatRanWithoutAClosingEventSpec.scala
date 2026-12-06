package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class NodesThatRanWithoutAClosingEventSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private val stackSpecWithPops: String = "run started\n" + eventLogOfStartedSuite("StackSpec", popsTest)

  Feature("Nodes that ran without a closing event") {
    info(
      "A suite, scope or test ran where an event that ScalaTest sends reports it or a node below it. A suite, scope or test is opened where an event that ScalaTest sends reports that the node started. A node's closing event is the event that reports how that node ended."
    )
    info("A suite, scope or test that ran and has no closing event is aborted once its run's event stream has ended, whether or not the node was opened.")
    info("Whether a run completed, aborted, stopped or does not finish does not change which of its suites, scopes and tests are aborted for having no closing event.")

    Scenario("A test that ran by sending only a message is aborted in a run that completed") {
      Given("test `pops` of suite `StackSpec` sent the info `pushing 3`")
      val sentTheInfo = """test "pops": InfoProvided(message: "pushing 3")"""
      And("test `pops` sent no other event")
      And("the run reported that it completed")
      val completed = Vector("""suite "StackSpec": SuiteCompleted""", "run ended completed")

      When("the run's event stream ends")
      val root = rootAfterRunOf((stackSpecWithPops +: sentTheInfo +: completed)*)

      Then("test `pops` should be aborted")
      root.nodeNamed("pops").execution.outcome shouldBe Some(NodeOutcome.Aborted)
    }

    Scenario("An opened test is aborted in a run that does not finish") {
      Given("test `pops` of suite `StackSpec` was opened")
      val startedPops = """test "pops": TestStarting"""
      And("test `pops` has no closing event")

      When("the run does not finish")
      val root = rootAfterRunOf(stackSpecWithPops, startedPops)

      Then("test `pops` should be aborted")
      root.nodeNamed("pops").execution.outcome shouldBe Some(NodeOutcome.Aborted)
    }
  }
}
