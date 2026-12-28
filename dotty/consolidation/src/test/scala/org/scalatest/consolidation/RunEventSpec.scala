package org.scalatest.consolidation

import java.time.Instant
import org.scalatest.consolidation.testresults.state.StateBuilders
import org.scalatest.events.MalformedTestEventLogException
import org.scalatest.events.TestEventLogEvent
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class RunEventSpec extends AnyWordSpec with should.Matchers with StateBuilders {

  private val addsStarts: String =
    """|suite "CalculatorSuite": SuiteStarting
       |test "adds": TestStarting"""

  "A line of a run's test event log" when {

    "it holds the run's start" should {
      "be decoded to an event naming the run's process" in {
        RunEvent.decode("""{"item":"runStarted","pid":4242,"startTime":"2026-01-02T03:04:05.678Z"}""").process shouldBe
          Some(RunProcess(Pid(4242L), Instant.parse("2026-01-02T03:04:05.678Z")))
      }
    }

    "it holds the run's start with a start time that is not an instant" should {
      "throw, naming the start time and the line as it was given" in {
        val line = """{ "item": "runStarted", "pid": 4242, "startTime": "yesterday" }"""
        val thrown = intercept[MalformedTestEventLogException](RunEvent.decode(line))
        thrown.reason shouldBe "the run's start time is not an instant: yesterday"
        thrown.line shouldBe line
      }
    }

    "it holds another event" should {
      "be decoded to an event naming no process" in {
        RunEvent.decode("""{"item":"runEnded","outcome":"completed"}""").process shouldBe None
      }
    }

    "it is not an event" should {
      "throw, naming the line" in {
        intercept[MalformedTestEventLogException](RunEvent.decode("not an event")).line shouldBe "not an event"
      }
    }
  }

  "A run's start event whose start time is not an instant" should {
    "throw, naming the start time and the event's line, instead of becoming a run event" in {
      val thrown = intercept[MalformedTestEventLogException](RunEvent.of(TestEventLogEvent.RunStarted(4242L, "yesterday")))
      thrown.reason shouldBe "the run's start time is not an instant: yesterday"
      thrown.line shouldBe """{"item":"runStarted","pid":4242,"startTime":"yesterday"}"""
    }
  }

  "A run's event" should {
    for (
      (event, notation) <- Vector(
        ("a test failed", """test "adds": TestFailed"""),
        ("a test was canceled", """test "adds": TestCanceled"""),
        ("a suite aborted", """suite "CalculatorSuite": SuiteAborted"""),
        ("the run stopped", "run: RunStopped"),
        ("the run aborted", "run: RunAborted"),
        ("the run ended as stopped", "run ended stopped"),
        ("the run ended as aborted", "run ended aborted")
      )
    ) {
      s"be able to fail a node where it reports that $event" in {
        runEventsOf(calculatorStructure, addsStarts, notation).last.canFailANode shouldBe true
      }
    }

    for (
      (event, notation) <- Vector(
        ("a test succeeded", """test "adds": TestSucceeded"""),
        ("a test is pending", """test "adds": TestPending"""),
        ("a suite completed", """suite "CalculatorSuite": SuiteCompleted"""),
        ("the run completed", "run: RunCompleted"),
        ("the run ended as completed", "run ended completed")
      )
    ) {
      s"not be able to fail a node where it reports that $event" in {
        runEventsOf(calculatorStructure, addsStarts, notation).last.canFailANode shouldBe false
      }
    }
  }
}
