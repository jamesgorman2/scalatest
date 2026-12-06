package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class NodesThatRanWithoutAClosingEventSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with EmittedRuns {

  private val stackSpecWithPops: String =
    """
    run started
    structure
      suite "StackSpec", class "samples.StackSpec"
        test "pops", label "- pops"
    suite "StackSpec": SuiteStarting
    """

  private def rootAfterTheEventStreamOf(eventLogParts: String*): ConsolidatedRoot = {
    val consolidation = started()
    When("the run's event stream ends")
    consolidation.addRunOf(eventLogParts.map(TestRunPart.Events(_))*)
    consolidation.rootAfterEndingInto()
  }

  Feature("Nodes that ran without a closing event") {
    info("A suite, scope or test ran where an event that ScalaTest sends reports it or a node below it.")
    info("A node's closing event is the event that reports how that node ended.")
    info(
      "A pseudo-suite is a suite that ScalaTest creates only to run another suite's tests, such as `DistributedTestRunnerSuite`, the instance that `ConfigMapWrapperSuite` wraps, or the per-test instance that `OneInstancePerTest`, `RandomTestOrder` or `ParallelTestExecution` creates."
    )

    info("Rule: A suite, scope or test that ran and has no closing event, other than a pseudo-suite, is aborted once its run's event stream has ended")
    info("This holds in every run: a run that completed, aborted or stopped, and a run that does not finish.")
    info("A run does not finish where its event stream ends without recording how the run ended, as when its process dies.")
    info("This holds whether or not the node's start was reported.")
    info("A suite that user code runs itself, such as a suite that a test runs, is not a pseudo-suite.")

    Scenario("A test that ran by sending only a message is aborted in a run that completed") {
      Given("test `pops` of suite `StackSpec` sent the info `pushing 3`")
      val sentTheInfo = """test "pops": InfoProvided(message: "pushing 3")"""
      And("test `pops` sent no other event")
      And("the run reported that it completed")
      val completed = Vector("""suite "StackSpec": SuiteCompleted""", "run ended completed")

      val root = rootAfterTheEventStreamOf((stackSpecWithPops +: sentTheInfo +: completed)*)

      Then("test `pops` should be aborted")
      root.nodeNamed("pops").execution.outcome shouldBe Some(NodeOutcome.Aborted)
    }

    Scenario("A suite that a test ran is aborted where it has no closing event") {
      Given("test `runs the helper` of suite `OuterSpec` ran suite `HelperSpec`")
      val ranTheHelper =
        """
        run started
        structure
          suite "OuterSpec", class "samples.OuterSpec"
            test "runs the helper", label "- runs the helper"
        suite "OuterSpec": SuiteStarting
        test "runs the helper": TestStarting
        structure under test "runs the helper"
          suite "HelperSpec", class "samples.HelperSpec"
            test "helps", label "- helps"
        test "helps": TestStarting
        test "helps": TestSucceeded
        test "runs the helper": TestSucceeded
        """
      And("suite `HelperSpec` has no closing event")
      And("the run reported that it completed")
      val completed = Vector("""suite "OuterSpec": SuiteCompleted""", "run ended completed")

      val root = rootAfterTheEventStreamOf((ranTheHelper +: completed)*)

      Then("suite `HelperSpec` should be aborted")
      root.nodeNamed("HelperSpec").execution.outcome shouldBe Some(NodeOutcome.Aborted)
    }

    Scenario("A started test is aborted in a run that does not finish") {
      Given("test `pops` of suite `StackSpec` started")
      val startedPops = """test "pops": TestStarting"""
      And("test `pops` has no closing event")
      And("the run's event stream does not record how the run ended")

      val root = rootAfterTheEventStreamOf(stackSpecWithPops, startedPops)

      Then("test `pops` should be aborted")
      root.nodeNamed("pops").execution.outcome shouldBe Some(NodeOutcome.Aborted)
    }

    Scenario("A pseudo-suite with no closing event is not aborted") {
      Given("suite `StackSpec` mixes in `OneInstancePerTest`")
      And("each test of suite `StackSpec` ran in a per-test instance that has no closing event")
      And("suite `StackSpec` completed")
      val eventLog = eventLogOfFrameworkRun(Seq(classOf[samples.StackSpec]))
      val consolidation = started()

      When("the run's event stream ends")
      consolidation.addRunOf(eventLog)

      Then("no suite of the run should be aborted")
      consolidation.rootAfterEndingInto().abortedSuites shouldBe empty
    }
  }
}
