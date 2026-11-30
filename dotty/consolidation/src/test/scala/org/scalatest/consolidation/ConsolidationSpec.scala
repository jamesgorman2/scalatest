package org.scalatest.consolidation

import java.time.Instant
import scala.collection.mutable
import org.scalatest.events.JsonValue
import org.scalatest.events.MalformedTestEventLogException
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestRunPart
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ConsolidationSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns with JsonOutputs {

  private final case class LateAddition(description: String, add: Consolidation => Unit)

  private def moduleNodeAfter(record: (Consolidation, SettableClock) => Unit): JsonValue = {
    val clock = clockAt(0L)
    jsonOutputAfter(clock)(consolidation => record(consolidation, clock)).module
  }

  private def stateAfterRunOf(testEvents: String*): ConsolidationState = {
    val consolidation = started()
    consolidation.addRunOf(runOfCalculatorSuite(testEvents*))
    consolidation.state
  }

  "A consolidation" when {

    "started" should {
      "be open" in {
        started().state shouldBe ConsolidationState.Open
      }
    }

    "given a run" should {
      "make the run with the factory it was given, passing the run's module and worker" in {
        var made = Vector.empty[(ModuleName, Option[Worker])]
        val consolidation = new Consolidation(
          moduleSelectors = Vector.empty,
          buildTool = buildTool,
          now = clockAt(0L),
          newRun = (runModule, worker) => {
            made :+= (runModule -> worker)
            RunAssembly(runModule, worker)
          }
        )
        consolidation.addRun(module, Some(workerAt(1, 2)))(_ => ())
        made shouldBe Vector(module -> Some(workerAt(1, 2)))
      }
    }

    "given a run whose events report no failure" should {
      "stay open" in {
        stateAfterRunOf("""test "adds": TestStarting""", """test "adds": TestSucceeded""") shouldBe ConsolidationState.Open
      }

      "stay open where a test is ignored or pending" in {
        val consolidation = started()
        consolidation.addRunOf(
          TestRunPart.Events(
            """
            run started
            structure
              suite "CalculatorSuite", class "samples.CalculatorSuite"
                scope "A calculator", label "A calculator"
                test "adds", label "- adds"
                test "divides", label "- divides"
            suite "CalculatorSuite": SuiteStarting
            scope "A calculator": ScopePending
            test "adds": TestIgnored
            test "divides": TestStarting
            test "divides": TestPending
            suite "CalculatorSuite": SuiteCompleted
            run ended completed
            """
          )
        )
        consolidation.state shouldBe ConsolidationState.Open
      }
    }

    "given a run with a test that failed" should {
      "be open and failed" in {
        stateAfterRunOf("""test "adds": TestStarting""", """test "adds": TestFailed""") shouldBe ConsolidationState.OpenFailed
      }
    }

    "given a run with a test that was cancelled" should {
      "be open and failed" in {
        stateAfterRunOf("""test "adds": TestStarting""", """test "adds": TestCanceled""") shouldBe ConsolidationState.OpenFailed
      }
    }

    "given a run with a suite that aborted" should {
      "be open and failed" in {
        val consolidation = started()
        consolidation.addRunOf(
          TestRunPart.Events(
            """
            run started
            structure
              suite "CalculatorSuite", class "samples.CalculatorSuite"
            suite "CalculatorSuite": SuiteStarting
            suite "CalculatorSuite": SuiteAborted
            run ended completed
            """
          )
        )
        consolidation.state shouldBe ConsolidationState.OpenFailed
      }
    }

    "given a process that ended before any run existed in it" should {
      "be open and failed" in {
        val consolidation = started()
        consolidation.addProcessEndedBeforeAnyRun(module)
        consolidation.state shouldBe ConsolidationState.OpenFailed
      }
    }

    "given a failure attached to a module" should {
      "be open and failed" in {
        val consolidation = started()
        consolidation.addModuleFailure(module, "the module's tests did not start")
        consolidation.state shouldBe ConsolidationState.OpenFailed
      }
    }

    "given output attached to a module" should {
      "stay open" in {
        val consolidation = started()
        consolidation.addModuleOutput(module, CapturedLine.Stderr("warn: slow discovery\n"))
        consolidation.state shouldBe ConsolidationState.Open
      }
    }

    "ended after a failure attached to a module" should {
      "be ended and failed" in {
        val consolidation = started()
        consolidation.addModuleFailure(module, "the module's tests did not start")
        consolidation.end() shouldBe ConsolidationState.EndedFailed
      }
    }

    for (
      lateAddition <- Vector(
        LateAddition("a failure attached to a module", _.addModuleFailure(module, "too late")),
        LateAddition("output attached to a module", _.addModuleOutput(module, CapturedLine.Stdout("too late\n"))),
        LateAddition("a process that ended before any run existed in it", _.addProcessEndedBeforeAnyRun(module))
      )
    ) {
      s"ended, then given ${lateAddition.description}" should {
        "be refused" in {
          val consolidation = started()
          consolidation.end()
          an[IllegalStateException] should be thrownBy lateAddition.add(consolidation)
        }
      }
    }

    "ended with nothing failed" should {
      "be ended" in {
        val consolidation = started()
        consolidation.addRunOf(runOfCalculatorSuite("""test "adds": TestStarting""", """test "adds": TestSucceeded"""))
        consolidation.end()
        consolidation.state shouldBe ConsolidationState.Ended
      }
    }

    "ended after a failure" should {
      "be ended and failed" in {
        val consolidation = started()
        consolidation.addProcessEndedBeforeAnyRun(module)
        consolidation.end()
        consolidation.state shouldBe ConsolidationState.EndedFailed
      }
      "give that state as it ends" in {
        val consolidation = started()
        consolidation.addProcessEndedBeforeAnyRun(module)
        consolidation.end() shouldBe ConsolidationState.EndedFailed
      }
    }

    "ended twice" should {
      "be refused" in {
        val consolidation = started()
        consolidation.end()
        an[IllegalStateException] should be thrownBy consolidation.end()
      }
    }

    "ended while a run's event stream is being fed" should {
      "be refused, staying open" in {
        val consolidation = started()
        consolidation.addRun(module) { feed =>
          feed.addAll(runWithSucceededTest)
          (the[IllegalStateException] thrownBy consolidation.end()).getMessage shouldBe "the event stream of a run under core.test has not ended"
          consolidation.state shouldBe ConsolidationState.Open
        }
        consolidation.end() shouldBe ConsolidationState.Ended
      }
    }

    "written before it has ended" should {
      "be refused, writing nothing" in {
        val output = new HumanReadableLines
        val consolidation = started()
        consolidation.addRunOf(runWithSucceededTest)
        (the[IllegalStateException] thrownBy consolidation.write(Vector(output.coloured))).getMessage shouldBe "the consolidation has not ended"
        output.lines shouldBe empty
      }
    }

    "written twice" should {
      "write the same output each time" in {
        val first = new HumanReadableLines
        val second = new HumanReadableLines
        val consolidation = started()
        consolidation.addRunOf(runWithSucceededTest)
        consolidation.endInto(first.coloured)
        consolidation.write(Vector(second.coloured))
        second.lines shouldBe first.lines
      }
    }

    "given a run after it has ended" should {
      "be refused" in {
        val consolidation = started()
        consolidation.end()
        an[IllegalStateException] should be thrownBy consolidation.addRun(module)(_ => ())
      }
    }

    "given a run whose feeding throws" should {
      "end the run's event stream, then rethrow" in {
        val consolidation = started()
        val failure = new RuntimeException("reading failed")
        val thrown = intercept[RuntimeException] {
          consolidation.addRun(module) { feed =>
            feed.addAll(TestRunPart.Events("run started"))
            throw failure
          }
        }
        thrown shouldBe failure
        consolidation.state shouldBe ConsolidationState.OpenFailed
        consolidation.end()
        consolidation.state shouldBe ConsolidationState.EndedFailed
      }
    }

    "started" should {
      "take its start time from its clock" in {
        jsonOutputAfter(clockAt(1000L))(_ => ()).root("startedAt") shouldBe integer(1000L)
      }
    }

    "ended" should {
      "take its end time from its clock" in {
        val clock = clockAt(1000L)
        val root = jsonOutputAfter(clock)(_ => clock.setTo(1600L)).root
        (root("endedAt"), root("duration")) shouldBe ((integer(1600L), integer(600L)))
      }
    }

    "given a module started, then ended" should {
      "take the module's start and end times from its clock" in {
        val moduleNode = moduleNodeAfter { (consolidation, clock) =>
          clock.setTo(2000L)
          consolidation.startModule(module)
          clock.setTo(2750L)
          consolidation.endModule(module)
        }
        (moduleNode("startedAt"), moduleNode("endedAt"), moduleNode("duration")) shouldBe ((integer(2000L), integer(2750L), integer(750L)))
      }
    }

    "given a module started but not ended" should {
      "give the module a start time but no end time" in {
        val moduleNode = moduleNodeAfter { (consolidation, clock) =>
          clock.setTo(2000L)
          consolidation.startModule(module)
          clock.setTo(2750L)
        }
        moduleNode("startedAt") shouldBe integer(2000L)
        moduleNode.keys should contain noneOf ("endedAt", "duration")
      }
    }

    "given a module ended without being started" should {
      "give the module an end time but no start time" in {
        val moduleNode = moduleNodeAfter { (consolidation, clock) =>
          clock.setTo(2750L)
          consolidation.endModule(module)
        }
        moduleNode("endedAt") shouldBe integer(2750L)
        moduleNode.keys should contain noneOf ("startedAt", "duration")
      }
    }

    "given a module started twice" should {
      "hold only the later start time" in {
        val moduleNode = moduleNodeAfter { (consolidation, clock) =>
          clock.setTo(1000L)
          consolidation.startModule(module)
          clock.setTo(3000L)
          consolidation.startModule(module)
        }
        moduleNode("startedAt") shouldBe integer(3000L)
      }
    }

    "given a module started again after it ended" should {
      "hold only the later start time, with no end time" in {
        val moduleNode = moduleNodeAfter { (consolidation, clock) =>
          clock.setTo(1000L)
          consolidation.startModule(module)
          clock.setTo(2000L)
          consolidation.endModule(module)
          clock.setTo(3000L)
          consolidation.startModule(module)
        }
        moduleNode("startedAt") shouldBe integer(3000L)
        moduleNode.keys should contain noneOf ("endedAt", "duration")
      }
    }

    "given a module ended twice" should {
      "keep its start time and hold only the later end time" in {
        val moduleNode = moduleNodeAfter { (consolidation, clock) =>
          clock.setTo(1000L)
          consolidation.startModule(module)
          clock.setTo(2000L)
          consolidation.endModule(module)
          clock.setTo(3000L)
          consolidation.endModule(module)
        }
        (moduleNode("startedAt"), moduleNode("endedAt")) shouldBe ((integer(1000L), integer(3000L)))
      }
    }

    for (
      lateTiming <- Vector(
        LateAddition("a module's start", _.startModule(module)),
        LateAddition("a module's end", _.endModule(module))
      )
    ) {
      s"given ${lateTiming.description} after it has ended" should {
        "be refused" in {
          val consolidation = started()
          consolidation.end()
          an[IllegalStateException] should be thrownBy lateTiming.add(consolidation)
        }
      }
    }

    "given an event after the run's event stream has ended" should {
      "be refused" in {
        val consolidation = started()
        val feeds = mutable.ArrayBuffer.empty[RunFeed]
        consolidation.addRun(module)(feed => feeds += feed)
        an[IllegalStateException] should be thrownBy feeds.head.add("run ended completed".toRunEvent)
      }
    }

    "given a captured line after the run's event stream has ended" should {
      "show the line under the run" in {
        val output = new HumanReadableLines
        val consolidation = started()
        val feeds = mutable.ArrayBuffer.empty[RunFeed]
        consolidation.addRun(module)(feed => feeds += feed)
        feeds.head.add(CapturedLine.Stdout("late"))
        consolidation.endInto(output.uncoloured)
        output.linesWithoutSummaryLine shouldBe Vector("[core.test]", "  Run 1:", "    [stdout] late")
      }
    }

    "ended with colour off" should {
      "write the same text as with colour on, without ANSI escape sequences" in {
        def outputWith(formattingCharacters: FormattingCharacter*): HumanReadableLines =
          outputAfter(formattingCharacters)(_.addRunOf(runOfCalculatorSuite("""test "adds": TestStarting""", """test "adds": TestFailed""")))

        val uncoloured = outputWith(FormattingCharacter.WithoutColour)
        uncoloured.lines.mkString should not include "\u001b"
        uncoloured.lines shouldBe outputWith().lines.map(_.replaceAll("\u001b\\[[0-9;]*m", ""))
        uncoloured.linesWithoutSummaryLine shouldBe Vector("[core.test]", "  CalculatorSuite:", "    - adds *** FAILED ***")
      }
    }
  }

  "A line of a run's test event log" when {

    "it holds the run's start" should {
      "be decoded to an event naming the run's process" in {
        RunEvent.decode("""{"item":"runStarted","pid":4242,"startTime":"2026-01-02T03:04:05.678Z"}""").runProcess shouldBe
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
        RunEvent.decode("""{"item":"runEnded","outcome":"completed"}""").runProcess shouldBe None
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
}
