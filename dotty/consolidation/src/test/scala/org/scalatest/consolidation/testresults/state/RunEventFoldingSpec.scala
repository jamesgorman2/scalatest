package org.scalatest.consolidation.testresults.state

import java.time.Duration
import java.time.Instant
import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.events.Summary
import org.scalatest.events.TestEvent
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TopOfClass
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class RunEventFoldingSpec extends AnyWordSpec with should.Matchers with RunTrees {

  private val summary = Summary(1, 2, 3, 4, 5, 6, 7, 8)

  private val closingOfTheFirstEvent = (at(500L), Some(Duration.ofMillis(400L)), Some(summary))

  private val rowSuiteWithAddsStarted: String =
    """|structure
       |  suite "RowSuite", class "samples.RowSuite"
       |    test "adds", label "- adds"
       |suite "RowSuite": SuiteStarting
       |test "adds": TestStarting(timeStamp: 100)"""

  private def addRunEvents(run: RunResultStateBuilder, events: TestEvent*): Unit =
    events.foreach(event => run.add(RunEvent.of(TestEventLogEvent.ScalaTestEvent(None, event))))

  private def stateOfRunClosedBy(events: TestEvent*): ConsolidatedTestResultState = {
    val consolidation = started()
    addRunEvents(consolidation.module(core).addRun(None), events*)
    consolidation.state
  }

  private def closingOf(state: ConsolidatedTestResultState): (Option[Instant], Option[Duration], Option[Summary]) = {
    val run = state.onlyRunOfCoreTest
    (run.duration.endedAt, run.reportedDuration, run.summary)
  }

  private val closedByARunCompletedThenARunStoppedAndARunAborted: Vector[TestEvent] = Vector(
    TestEvent.RunCompleted(Some(400L), Some(summary), None, "main", 500L),
    TestEvent.RunStopped(Some(600L), None, None, "main", 700L),
    TestEvent.RunAborted("boom", None, Some(800L), None, None, "main", 900L)
  )

  private def onlyMessageOfAddsGiven(message: String): Message =
    stateOfOpenRunGiven(calculatorStructure, """test "adds": TestStarting""", message).nodeNamed("adds").messages match {
      case Vector(only) => only.message
      case messages     => fail(s"expected one message to adds, but it holds ${messages.size}")
    }

  private val stackScopeRanOnceAndOpenedAgain: String =
    """|structure
       |  suite "StackSuite", class "samples.StackSuite"
       |    scope "A stack", label "A stack"
       |      test "pops", label "- pops"
       |suite "StackSuite": SuiteStarting
       |scope "A stack": ScopeOpened
       |test "pops": TestStarting
       |test "pops": TestSucceeded
       |scope "A stack": ScopeClosed
       |scope "A stack" execution 2: ScopeOpened"""

  private def placesOfMessagesToTheStackScopesSecondExecutionAfter(events: String*): Vector[Int] =
    stateOfOpenRunGiven((stackScopeRanOnceAndOpenedAgain +: events)*).nodesNamed("A stack") match {
      case Vector(_, second) => second.messages.map(_.childrenBefore)
      case executions        => fail(s"expected two executions of the scope, but the run holds ${executions.size}")
    }

  private val retrySuiteWithFlakyFailed: String =
    """|structure
       |  suite "RetrySuite", class "samples.RetrySuite"
       |    test "flaky", label "- flaky"
       |suite "RetrySuite": SuiteStarting
       |test "flaky": TestStarting
       |test "flaky": TestFailed(throwable: java.lang.IllegalStateException "not yet")"""

  private def placesOfMessagesToRetrySuiteAfter(events: String*): Vector[Int] =
    stateOfOpenRunGiven((retrySuiteWithFlakyFailed +: events)*).nodeNamed("RetrySuite").messages.map(_.childrenBefore)

  "A run" when {

    "given two RunStarting events" should {
      "take how it started from the first" in {
        val state = stateOfOpenRunGiven("run: RunStarting(timeStamp: 100, testCount: 2)", "run: RunStarting(timeStamp: 200, testCount: 5)")
        state.onlyRunOfCoreTest.start.map(start => (start.at, start.testCount)) shouldBe at(100L).map((_, 2))
      }
    }

    "given two DiscoveryStarting events" should {
      "start its discovery at the first" in {
        val state = stateOfOpenRunGiven(
          """|run: DiscoveryStarting(timeStamp: 110)
             |run: DiscoveryStarting(timeStamp: 120)
             |run: DiscoveryCompleted(timeStamp: 125)"""
        )
        state.onlyRunOfCoreTest.discovery shouldBe Some(TimeRange(at(110L), at(125L)))
      }
    }

    "given two DiscoveryCompleted events" should {
      "end its discovery at the first" in {
        val state = stateOfOpenRunGiven(
          """|run: DiscoveryStarting(timeStamp: 110)
             |run: DiscoveryCompleted(timeStamp: 125)
             |run: DiscoveryCompleted(timeStamp: 140)"""
        )
        state.onlyRunOfCoreTest.discovery shouldBe Some(TimeRange(at(110L), at(125L)))
      }
    }

    "closed by a RunCompleted" should {
      "take its end time, reported duration and summary from it" in {
        closingOf(stateOfRunClosedBy(TestEvent.RunCompleted(Some(400L), Some(summary), None, "main", 500L))) shouldBe closingOfTheFirstEvent
      }
    }

    "closed by a RunStopped" should {
      "take its end time, reported duration and summary from it" in {
        closingOf(stateOfRunClosedBy(TestEvent.RunStopped(Some(400L), Some(summary), None, "main", 500L))) shouldBe closingOfTheFirstEvent
      }
    }

    "closed by a RunAborted" should {
      "take its end time, reported duration and summary from it" in {
        closingOf(stateOfRunClosedBy(TestEvent.RunAborted("boom", None, Some(400L), Some(summary), None, "main", 500L))) shouldBe
          closingOfTheFirstEvent
      }
    }

    "closed by a RunCompleted, then given a RunStopped and a RunAborted" should {
      "keep the RunCompleted's end time, reported duration and summary" in {
        closingOf(stateOfRunClosedBy(closedByARunCompletedThenARunStoppedAndARunAborted*)) shouldBe closingOfTheFirstEvent
      }
      "end a test left without a closing event at the RunAborted's time, once the run has ended" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, rowSuiteWithAddsStarted)
        addRunEvents(run, closedByARunCompletedThenARunStoppedAndARunAborted*)
        run.end()
        consolidation.state.nodeNamed("adds").duration shouldBe TimeRange(at(100L), at(900L))
      }
    }

    "given two RunAborted events" should {
      "be aborted with the first's message and throwable" in {
        val state = stateOfOpenRunGiven(
          """|run: RunAborted(message: "out of heap", throwable: java.lang.OutOfMemoryError "Java heap space")
             |run: RunAborted(message: "out of metaspace", throwable: java.lang.OutOfMemoryError "Metaspace")"""
        )
        state.onlyRunOfCoreTest.outcome match {
          case Some(NodeResultState.Aborted(AbortCause.Reported(message, throwable))) =>
            (message, throwable.flatMap(_.message)) shouldBe ((Some("out of heap"), Some("Java heap space")))
          case other                                                              => fail(s"expected the run to have aborted as reported, but its outcome is $other")
        }
      }
    }

    "given two structures of a suite, the first holding only a nested suite" should {
      "place the nested suite before the test the second structure adds" in {
        val state = stateOfOpenRunGiven(
          """|structure
             |  suite "OuterSuite", class "samples.OuterSuite"
             |    suite "InnerSuite", class "samples.InnerSuite"
             |structure
             |  suite "OuterSuite", class "samples.OuterSuite"
             |    test "adds", label "- adds""""
        )
        state.outline shouldBe Vector("OuterSuite", "  InnerSuite", "  adds")
      }
    }
  }

  "A message" when {

    "read from an InfoProvided" should {
      "be an info message with its text, time, location, throwable and thread" in {
        val message = onlyMessageOfAddsGiven(
          """test "adds": InfoProvided(message: "hello", throwable: java.lang.RuntimeException "boom", location: TopOfClass("samples.CalculatorSuite"), threadName: "pool-1", timeStamp: 100)"""
        )
        (message.kind, message.text, message.at, message.location, message.throwable.map(thrown => (thrown.className, thrown.message)), message.threadName) shouldBe
          ((MessageKind.Info, "hello", Instant.ofEpochMilli(100L), Some(TopOfClass("samples.CalculatorSuite")), Some(("java.lang.RuntimeException", Some("boom"))), "pool-1"))
      }
    }

    "read from a NoteProvided" should {
      "be a note message" in {
        onlyMessageOfAddsGiven("""test "adds": NoteProvided(message: "hello")""").kind shouldBe MessageKind.Note
      }
    }

    "read from an AlertProvided" should {
      "be an alert message" in {
        onlyMessageOfAddsGiven("""test "adds": AlertProvided(message: "hello")""").kind shouldBe MessageKind.Alert
      }
    }

    "read from a MarkupProvided" should {
      "be a markup message with its text and no throwable" in {
        val message = onlyMessageOfAddsGiven("""test "adds": MarkupProvided(text: "*bold*")""")
        (message.kind, message.text, message.throwable) shouldBe ((MessageKind.Markup, "*bold*", None))
      }
    }
  }

  "A message to a scope's second execution" when {

    "reported before its test ran again" should {
      "come before every child of that execution" in {
        placesOfMessagesToTheStackScopesSecondExecutionAfter("""scope "A stack" execution 2: InfoProvided(message: "before pops")""") shouldBe Vector(0)
      }
    }

    "reported after its test started in that execution" should {
      "come after the test's execution" in {
        placesOfMessagesToTheStackScopesSecondExecutionAfter(
          """|test "pops" execution 2: TestStarting
             |scope "A stack" execution 2: InfoProvided(message: "after pops")"""
        ) shouldBe Vector(1)
      }
    }
  }

  "A suite's message" when {

    "reported between a test's two executions" should {
      "come after the first execution and before the second" in {
        placesOfMessagesToRetrySuiteAfter(
          """|suite "RetrySuite": InfoProvided(message: "retrying")
             |test "flaky" execution 2: TestStarting
             |test "flaky" execution 2: TestSucceeded"""
        ) shouldBe Vector(1)
      }
    }

    "reported once the test's second execution has started" should {
      "come after both executions" in {
        placesOfMessagesToRetrySuiteAfter(
          """|test "flaky" execution 2: TestStarting
             |suite "RetrySuite": InfoProvided(message: "retried")
             |test "flaky" execution 2: TestSucceeded"""
        ) shouldBe Vector(2)
      }
    }
  }
}
