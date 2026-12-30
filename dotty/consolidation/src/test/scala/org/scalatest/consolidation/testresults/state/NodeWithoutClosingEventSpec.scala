package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.testresults.state.NodeResultState.{ AbortCause, NotRunReason }
import org.scalatest.events.RunOutcome
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class NodeWithoutClosingEventSpec extends AnyWordSpec with should.Matchers {

  private val skippedByItsSuite: NodeWithoutClosingEvent = NodeWithoutClosingEvent(
    ignoredWithoutEvent = false,
    ran = false,
    belowAbortedSuite = false,
    TopLevelSuiteInRun(
      ended = true,
      isOfLastTestClass = false,
      runHaltedBeforeItEnded = false,
      runStatus = RunStatus.Ended,
      runEnding = Some(RunOutcome.Completed)
    )
  )

  private def nodeIn(topLevelSuite: TopLevelSuiteInRun => TopLevelSuiteInRun): NodeWithoutClosingEvent =
    skippedByItsSuite.copy(topLevelSuite = topLevelSuite(skippedByItsSuite.topLevelSuite))

  private val haltOnFailure: Option[NodeResultState] = Some(NodeResultState.NotRun(NotRunReason.HaltOnFailure))
  private val couldNotStart: Option[NodeResultState] = Some(NodeResultState.NotRun(NotRunReason.CouldNotStart))
  private val runStopped: Option[NodeResultState] = Some(NodeResultState.NotRun(NotRunReason.RunStopped))
  private val abortedAsNotRun: Option[NodeResultState] = Some(NodeResultState.Aborted(AbortCause.NotRun))

  "A node without a closing event" when {

    "it is an ignored test without an event" should {
      "be ignored while its run is open" in {
        nodeIn(_.copy(runStatus = RunStatus.Open, runEnding = None)).copy(ignoredWithoutEvent = true).outcome shouldBe Some(NodeResultState.Ignored)
      }
      "be ignored even if it ran" in {
        skippedByItsSuite.copy(ignoredWithoutEvent = true, ran = true).outcome shouldBe Some(NodeResultState.Ignored)
      }
    }

    "it ran" should {
      "have no outcome while its run is open" in {
        nodeIn(_.copy(runStatus = RunStatus.Open, runEnding = None)).copy(ran = true).outcome shouldBe None
      }
      "be aborted with cause incomplete even if its run halted before its top-level suite ended" in {
        nodeIn(_.copy(ended = false, runHaltedBeforeItEnded = true)).copy(ran = true).outcome shouldBe
          Some(NodeResultState.Aborted(AbortCause.Incomplete))
      }
    }

    "it never ran, and its run halted before its top-level suite ended" should {
      "be not run, with the reason halt on failure, even if the run did not finish" in {
        nodeIn(_.copy(ended = false, runHaltedBeforeItEnded = true, runEnding = None)).outcome shouldBe haltOnFailure
      }
      "be not run, with the reason halt on failure, even if the run stopped" in {
        nodeIn(_.copy(isOfLastTestClass = true, runHaltedBeforeItEnded = true, runEnding = Some(RunOutcome.Stopped))).outcome shouldBe haltOnFailure
      }
      "be not run, with the reason could not start, if a suite above it aborted" in {
        nodeIn(_.copy(runHaltedBeforeItEnded = true)).copy(belowAbortedSuite = true).outcome shouldBe couldNotStart
      }
    }

    "it never ran, and a suite above it aborted" should {
      "be not run, with the reason could not start, even if the run stopped during its test class" in {
        nodeIn(_.copy(isOfLastTestClass = true, runEnding = Some(RunOutcome.Stopped))).copy(belowAbortedSuite = true).outcome shouldBe couldNotStart
      }
    }

    "it never ran, and its top-level suite did not end" should {
      "be not run, with the reason could not start, if the run never ended, even if the run reported that it stopped" in {
        nodeIn(_.copy(ended = false, isOfLastTestClass = true, runStatus = RunStatus.NotEnded, runEnding = Some(RunOutcome.Stopped))).outcome shouldBe couldNotStart
      }
      "be not run, with the reason run stopped, if the run stopped after it started on a later test class" in {
        nodeIn(_.copy(ended = false, runEnding = Some(RunOutcome.Stopped))).outcome shouldBe runStopped
      }
      "be aborted with cause not run if the run completed" in {
        nodeIn(_.copy(ended = false)).outcome shouldBe abortedAsNotRun
      }
    }

    "it never ran, and its top-level suite ended" should {
      "be not run, with the reason run stopped, if the run reported that it stopped and its test class is the last that the run started on, even if the run never ended" in {
        nodeIn(_.copy(isOfLastTestClass = true, runStatus = RunStatus.NotEnded, runEnding = Some(RunOutcome.Stopped))).outcome shouldBe runStopped
      }
      "be aborted with cause not run if its test class is the last that the run started on, but the run did not stop" in {
        nodeIn(_.copy(isOfLastTestClass = true, runEnding = None)).outcome shouldBe abortedAsNotRun
      }
    }
  }
}
