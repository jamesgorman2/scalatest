package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.testresults.state.NodeResultState.{ AbortCause, NotRunReason }
import org.scalatest.events.DecodedThrowable
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class NodeResultStateRulesSpec extends AnyWordSpec with should.Matchers with StateBuilders {

  private val stackStructure: String =
    """|structure
       |  suite "StackSpec", class "samples.StackSpec"
       |    scope "A stack", label "A stack"
       |      test "pushes", label "- pushes""""

  private val stackSpecStarts: String = """suite "StackSpec": SuiteStarting"""

  private val stackSpecCompletes: String = """suite "StackSpec": SuiteCompleted"""

  private val pushesSucceeds: String =
    """|test "pushes": TestStarting
       |test "pushes": TestSucceeded"""

  private val pushesSendsOnlyAMessage: String = """test "pushes": InfoProvided(message: "pushing 3")"""

  private val outerSpecRunningHelperSpec: String =
    """|structure
       |  suite "OuterSpec", class "samples.OuterSpec"
       |    test "runs the helper", label "- runs the helper"
       |suite "OuterSpec": SuiteStarting
       |test "runs the helper": TestStarting
       |structure under test "runs the helper"
       |  suite "HelperSpec", class "samples.HelperSpec"
       |    test "helps", label "- helps""""

  private val nestedSuitesStructure: String =
    """|structure
       |  suite "OuterSuites", class "samples.OuterSuites"
       |    suite "InnerSuite", class "samples.InnerSuite"
       |      test "inner", label "- inner""""

  private def stateAfterEndedRunOf(notations: String*): ConsolidatedTestResultState = {
    val consolidation = started()
    runOfCoreGiven(consolidation, notations*).end()
    consolidation.state
  }

  private def stateAfterEndedStackSpecRunOf(events: String*): ConsolidatedTestResultState = stateAfterEndedRunOf((stackStructure +: events)*)

  private def outcomeOfOnlyRunAfter(notations: String*): Option[NodeResultState] = stateAfterEndedRunOf(notations*).onlyRunOfCoreTest.outcome

  private def classAndMessageOf(throwable: Option[DecodedThrowable]): Option[(String, Option[String])] = throwable.map(thrown => (thrown.className, thrown.message))

  private def outcomeOfPushesAfter(closingEvent: String): Option[NodeResultState] = {
    val consolidation = started()
    runOfCoreGiven(consolidation, stackStructure, stackSpecStarts, """test "pushes": TestStarting""", s"""test "pushes": $closingEvent""")
    consolidation.state.nodeNamed("pushes").outcome
  }

  private val abortedWithNoClosingEvent: Option[NodeResultState] = Some(NodeResultState.Aborted(AbortCause.NoClosingEvent))

  "A suite, scope or test with no closing event" when {
    "its run ended without recording how" should {
      "be aborted with cause no closing event where it is a scope that opened" in {
        val state = stateAfterEndedStackSpecRunOf(stackSpecStarts, """scope "A stack": ScopeOpened""", pushesSucceeds)
        state.nodeNamed("A stack").outcome shouldBe abortedWithNoClosingEvent
      }
      "be aborted with cause no closing event where it is a scope that ran without opening" in {
        stateAfterEndedStackSpecRunOf(stackSpecStarts, pushesSucceeds).nodeNamed("A stack").outcome shouldBe abortedWithNoClosingEvent
      }
      "be aborted with cause no closing event where it is a suite that opened" in {
        stateAfterEndedStackSpecRunOf(stackSpecStarts).nodeNamed("StackSpec").outcome shouldBe abortedWithNoClosingEvent
      }
      "be aborted with cause no closing event where it is a test that opened" in {
        stateAfterEndedStackSpecRunOf(stackSpecStarts, """test "pushes": TestStarting""").nodeNamed("pushes").outcome shouldBe abortedWithNoClosingEvent
      }
      "be aborted with cause no closing event where it is a test that sent only a message" in {
        stateAfterEndedStackSpecRunOf(stackSpecStarts, pushesSendsOnlyAMessage).nodeNamed("pushes").outcome shouldBe abortedWithNoClosingEvent
      }
    }

    "its run completed" should {
      "be aborted with cause no closing event where it is a test that sent only a message" in {
        val state = stateAfterEndedStackSpecRunOf(stackSpecStarts, pushesSendsOnlyAMessage, stackSpecCompletes, runCompletes)
        state.nodeNamed("pushes").outcome shouldBe abortedWithNoClosingEvent
      }
    }

    "its run aborted" should {
      "be aborted with cause no closing event where it is a test that opened" in {
        val state = stateAfterEndedStackSpecRunOf(stackSpecStarts, """test "pushes": TestStarting""", "run: RunAborted", "run ended aborted")
        state.nodeNamed("pushes").outcome shouldBe abortedWithNoClosingEvent
      }
    }

    "its run stopped" should {
      "be aborted with cause no closing event where it is a test that sent only a message" in {
        val state = stateAfterEndedStackSpecRunOf(stackSpecStarts, pushesSendsOnlyAMessage, stackSpecCompletes, "run: RunStopped", "run ended stopped")
        state.nodeNamed("pushes").outcome shouldBe abortedWithNoClosingEvent
      }
    }
  }

  "A run that reported that it completed" should {
    "be aborted with cause node not closed where a test sent only a message" in {
      outcomeOfOnlyRunAfter(stackStructure, stackSpecStarts, pushesSendsOnlyAMessage, stackSpecCompletes, runCompletes) shouldBe
        Some(NodeResultState.Aborted(AbortCause.NodeNotClosed))
    }
    "be aborted with cause node not closed where a suite opened and has no closing event" in {
      outcomeOfOnlyRunAfter(stackStructure, stackSpecStarts, runCompletes) shouldBe Some(NodeResultState.Aborted(AbortCause.NodeNotClosed))
    }
    "be aborted with cause node not closed where a test opened below a suite that was never opened" in {
      outcomeOfOnlyRunAfter(
        outerSpecRunningHelperSpec,
        """|test "helps": TestStarting
           |test "runs the helper": TestSucceeded
           |suite "OuterSpec": SuiteCompleted""",
        runCompletes
      ) shouldBe Some(NodeResultState.Aborted(AbortCause.NodeNotClosed))
    }
  }

  "A suite and its test with no closing event, nested in a suite that reported that it aborted" should {
    val outerSuitesAbortAroundInnerSuite: Vector[String] = Vector(
      nestedSuitesStructure,
      """|suite "OuterSuites": SuiteStarting
         |suite "InnerSuite": SuiteStarting
         |test "inner": TestStarting
         |suite "OuterSuites": SuiteAborted(message: "database unreachable")""",
      runCompletes
    )
    "both be aborted with cause suite aborted around" in {
      val state = stateAfterEndedRunOf(outerSuitesAbortAroundInnerSuite*)
      Vector("InnerSuite", "inner").map(state.nodeNamed(_).outcome) shouldBe Vector.fill(2)(Some(NodeResultState.Aborted(AbortCause.SuiteAbortedAround)))
    }
    "not abort the run that completed" in {
      outcomeOfOnlyRunAfter(outerSuitesAbortAroundInnerSuite*) shouldBe None
    }
  }

  "The outcome not run" should {
    "not be failing if its reason is could not start" in {
      NodeResultState.NotRun(NotRunReason.CouldNotStart).isFailing shouldBe false
    }
    "not be failing if its reason is run stopped" in {
      NodeResultState.NotRun(NotRunReason.RunStopped).isFailing shouldBe false
    }
  }

  "A closing event that reports a failure" should {
    "make a test canceled, with its message and throwable" in {
      outcomeOfPushesAfter("""TestCanceled(message: "no database", throwable: java.lang.IllegalStateException "connection refused")""") match {
        case Some(NodeResultState.Canceled(message, throwable)) =>
          (message, classAndMessageOf(throwable)) shouldBe (("no database", Some(("java.lang.IllegalStateException", Some("connection refused")))))
        case other => fail(s"expected the test to be canceled, but its outcome is $other")
      }
    }
    "make a test failed, with its message, throwable and analysis" in {
      outcomeOfPushesAfter("""TestFailed(message: "1 did not equal 2", analysis: ["expected 2"], throwable: java.lang.IllegalStateException "boom")""") match {
        case Some(NodeResultState.Failed(message, throwable, analysis)) =>
          (message, classAndMessageOf(throwable), analysis) shouldBe
            (("1 did not equal 2", Some(("java.lang.IllegalStateException", Some("boom"))), Vector("expected 2")))
        case other => fail(s"expected the test to have failed, but its outcome is $other")
      }
    }
    "make a suite aborted as reported, with its message and throwable" in {
      val consolidation = started()
      runOfCoreGiven(
        consolidation,
        stackStructure,
        stackSpecStarts,
        """suite "StackSpec": SuiteAborted(message: "database unreachable", throwable: java.lang.IllegalStateException "no connection")"""
      )
      consolidation.state.nodeNamed("StackSpec").outcome match {
        case Some(NodeResultState.Aborted(AbortCause.Reported(message, throwable))) =>
          (message, classAndMessageOf(throwable)) shouldBe ((Some("database unreachable"), Some(("java.lang.IllegalStateException", Some("no connection")))))
        case other => fail(s"expected the suite to be aborted as reported, but its outcome is $other")
      }
    }
  }
}
