package org.scalatest.consolidation

import java.time.Instant
import scala.collection.mutable
import scala.util.Try
import org.scalatest.events.MalformedTestEventLogException
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestRunPart
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ConsolidationSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private final case class LateAddition(description: String, add: Consolidation => Unit)

  private final case class StateAndFailedModules(state: ConsolidationState, failedModules: Vector[ModuleName])

  private def moduleTimesAfter(record: (Consolidation, SettableClock) => Unit): TimeRange = {
    val clock = clockAt(0L)
    val consolidation = started(clock)
    record(consolidation, clock)
    consolidation.root.coreTest.times
  }

  private def rootAfter(act: Consolidation => Unit): ConsolidatedRoot = {
    val consolidation = started()
    act(consolidation)
    consolidation.end()
    consolidation.root
  }

  private def runOutcomeAfter(run: TestRunPart): Option[NodeOutcome] = rootAfter(_.addRunOf(run)).onlyRunOfCoreTest.outcome

  private def stateAndFailedModulesOf(consolidation: Consolidation): StateAndFailedModules =
    StateAndFailedModules(consolidation.state, consolidation.modulesFailingTheTestCommand)

  private def stateAndFailedModulesWhileFeeding(parts: TestRunPart*): StateAndFailedModules = {
    val consolidation = started()
    var whileFeeding = Option.empty[StateAndFailedModules]
    consolidation.addRun(module) { feed =>
      feed.addAll(parts*)
      whileFeeding = Some(stateAndFailedModulesOf(consolidation))
    }
    whileFeeding.getOrElse(fail("the consolidation never fed the run"))
  }

  private def stateAndFailedModulesAfterRunOf(parts: TestRunPart*): StateAndFailedModules = {
    val consolidation = started()
    consolidation.addRunOf(parts*)
    stateAndFailedModulesOf(consolidation)
  }

  private val openWithNoFailedModule = StateAndFailedModules(ConsolidationState.Open, Vector.empty)

  private val failedNamingTheRunsModule = StateAndFailedModules(ConsolidationState.OpenFailed, Vector(module))

  "A consolidation" when {

    "started" should {
      "be open" in {
        started().state shouldBe ConsolidationState.Open
      }
    }

    "given a run whose events report no failure" should {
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

    "given a completed run whose only test ran without a closing event" should {
      "give the run's module no test result" in {
        val consolidation = started()
        consolidation.addRunOf(runOfCalculatorSuite("""test "adds": InfoProvided(message: "adding")"""))
        consolidation.hasTestResult(module) shouldBe false
      }
    }

    "given a run that reported that it completed while an opened test has no closing event" should {
      "answer that the run's module has ended abnormally" in {
        val consolidation = started()
        consolidation.addRunOf(runOfCalculatorSuite("""test "adds": TestStarting"""))
        consolidation.hasEndedAbnormally(module) shouldBe true
      }
    }

    "given a completed run whose worker then ended without writing its result" should {
      "answer that the run's module, and no other, has ended abnormally" in {
        val consolidation = started()
        consolidation.addRunOfWorker(runWithSucceededTest).workerEnded(wroteResult = false)
        consolidation.addModuleWithNothingAttached(otherModule)
        (consolidation.hasEndedAbnormally(module), consolidation.hasEndedAbnormally(otherModule)) shouldBe ((true, false))
      }

      "fail, naming the run's module, only once told how the worker ended" in {
        val consolidation = started()
        val feed = consolidation.addRunOfWorker(runWithSucceededTest)
        val beforeTold = stateAndFailedModulesOf(consolidation)
        feed.workerEnded(wroteResult = false)
        (beforeTold, stateAndFailedModulesOf(consolidation)) shouldBe ((openWithNoFailedModule, failedNamingTheRunsModule))
      }
    }

    "given a completed run whose worker ended without writing its result before the run's event stream ended" should {
      "abort the run with reason process failed" in {
        val run = rootAfter { consolidation =>
          consolidation.addRun(module, Some(workerAt(0, 0))) { feed =>
            feed.addAll(runWithSucceededTest)
            feed.workerEnded(wroteResult = false)
          }
        }.onlyRunOfCoreTest
        (run.outcome, run.reason) shouldBe ((Some(NodeOutcome.Aborted), Some(RunAbortReason.ProcessFailed)))
      }
    }

    "given a completed run whose worker then ended having written its result" should {
      "give the run no outcome" in {
        rootAfter(_.addRunOfWorker(runWithSucceededTest).workerEnded(wroteResult = true)).onlyRunOfCoreTest.outcome shouldBe None
      }
    }

    "fed a failed test in a run whose event stream has not ended" should {
      "be open, failed, naming the run's module" in {
        stateAndFailedModulesWhileFeeding(runOfCalculatorSuiteEndingWith(Vector.empty, """test "adds": TestStarting""", """test "adds": TestFailed""")) shouldBe
          failedNamingTheRunsModule
      }
    }

    "fed a run whose event stream has not ended and whose registered test has not run" should {
      "stay open, naming no module" in {
        stateAndFailedModulesWhileFeeding(TestRunPart.Events(runEndingWith(Vector.empty, eventLogOfSuite("CalculatorSuite", addsTest)))) shouldBe
          openWithNoFailedModule
      }
    }

    "fed RunAborted and RunStopped events in a run whose event stream has not ended" should {
      "stay open, naming no module" in {
        stateAndFailedModulesWhileFeeding(TestRunPart.Events("run started\nrun: RunAborted\nrun: RunStopped")) shouldBe openWithNoFailedModule
      }
    }

    "fed a SuiteAborted event that names no node, as a DiscoverySuite's does, in a run whose event stream has not ended" should {
      "stay open, naming no module" in {
        stateAndFailedModulesWhileFeeding(TestRunPart.Events("run started\nrun: SuiteAborted")) shouldBe openWithNoFailedModule
      }
    }

    for (runOutcome <- Vector("aborted", "stopped")) {
      s"fed a runEnded event that records the run as $runOutcome, in a run whose test succeeded and whose event stream has not ended" should {
        "be open, failed, naming the run's module" in {
          stateAndFailedModulesWhileFeeding(runOfCalculatorSuiteEndingWith(Vector(s"run ended $runOutcome"), addsSucceeds*)) shouldBe
            failedNamingTheRunsModule
        }
      }
    }

    "given a completed run whose only test sent only a message" should {
      "be failed, naming the run's module" in {
        stateAndFailedModulesAfterRunOf(runOfCalculatorSuite("""test "adds": InfoProvided(message: "adding")""")) shouldBe
          failedNamingTheRunsModule
      }
    }

    "given a failure attached to the root" should {
      "be failed, naming no module" in {
        val consolidation = started()
        consolidation.addRootFailure("discovery failed")
        stateAndFailedModulesOf(consolidation) shouldBe StateAndFailedModules(ConsolidationState.OpenFailed, Vector.empty)
      }
    }

    "given three modules that failed, not in order by name, one named in upper case" should {
      "name them ordered by name, upper case before lower case" in {
        val consolidation = started()
        consolidation.addRun(ModuleName("b.test"))(_.addAll(runOfCalculatorSuite("""test "adds": TestStarting""", """test "adds": TestFailed""")))
        Vector("B.test", "a.test").foreach(name => consolidation.addModuleFailure(ModuleName(name), "the module's tests did not start"))
        consolidation.modulesFailingTheTestCommand shouldBe Vector(ModuleName("B.test"), ModuleName("a.test"), ModuleName("b.test"))
      }
    }

    "given output attached to a module" should {
      "stay open" in {
        val consolidation = started()
        consolidation.addModuleOutput(module, CapturedLine.Stderr("warn: slow discovery\n"))
        consolidation.state shouldBe ConsolidationState.Open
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

    "ended after a failure" should {
      "give that state as it ends" in {
        val consolidation = started()
        consolidation.addProcessEndedBeforeAnyRun(module)
        consolidation.end().state shouldBe ConsolidationState.EndedFailed
      }
    }

    "ended twice" should {
      "be refused, saying the consolidation has ended" in {
        val consolidation = started()
        consolidation.end()
        the[IllegalStateException] thrownBy consolidation.end() should have message "the consolidation has ended"
      }
    }

    "ended while a run's event stream is being fed" should {
      "stay open" in {
        val consolidation = started()
        consolidation.addRun(module) { feed =>
          feed.addAll(runWithSucceededTest)
          Try(consolidation.end())
          consolidation.state shouldBe ConsolidationState.Open
        }
      }

      "be refused, naming the run's module" in {
        val consolidation = started()
        consolidation.addRun(module) { _ =>
          the[IllegalStateException] thrownBy consolidation.end() should have message
            "the event stream of a run under core.test has not ended"
        }
      }
    }

    "written twice" should {
      "write the same output each time" in {
        val first = new HumanReadableLines
        val second = new HumanReadableLines
        val consolidation = started()
        consolidation.addRunOf(runWithSucceededTest)
        val ended = consolidation.end()
        ended.write(Vector(first.coloured))
        ended.write(Vector(second.coloured))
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

    "given a module started, then ended" should {
      "take the module's start and end times from its clock" in {
        val moduleTimes = moduleTimesAfter { (consolidation, clock) =>
          clock.setTo(2000L)
          consolidation.startModule(module)
          clock.setTo(2750L)
          consolidation.endModule(module)
        }
        moduleTimes shouldBe timesBetween(at(2000L), at(2750L))
      }
    }

    "given a module started but not ended" should {
      "give the module a start time but no end time" in {
        val moduleTimes = moduleTimesAfter { (consolidation, clock) =>
          clock.setTo(2000L)
          consolidation.startModule(module)
          clock.setTo(2750L)
        }
        moduleTimes shouldBe TimeRange.startingAt(at(2000L))
      }
    }

    "given a module ended without being started" should {
      "give the module an end time but no start time" in {
        val moduleTimes = moduleTimesAfter { (consolidation, clock) =>
          clock.setTo(2750L)
          consolidation.endModule(module)
        }
        moduleTimes shouldBe TimeRange(startedAt = None, endedAt = Some(at(2750L)))
      }
    }

    "given a module started twice" should {
      "hold only the later start time" in {
        val moduleTimes = moduleTimesAfter { (consolidation, clock) =>
          clock.setTo(1000L)
          consolidation.startModule(module)
          clock.setTo(3000L)
          consolidation.startModule(module)
        }
        moduleTimes.startedAt shouldBe Some(at(3000L))
      }
    }

    "given a module started again after it ended" should {
      "hold only the later start time, with no end time" in {
        val moduleTimes = moduleTimesAfter { (consolidation, clock) =>
          clock.setTo(1000L)
          consolidation.startModule(module)
          clock.setTo(2000L)
          consolidation.endModule(module)
          clock.setTo(3000L)
          consolidation.startModule(module)
        }
        moduleTimes shouldBe TimeRange.startingAt(at(3000L))
      }
    }

    "given a module ended twice" should {
      "keep its start time and hold only the later end time" in {
        val moduleTimes = moduleTimesAfter { (consolidation, clock) =>
          clock.setTo(1000L)
          consolidation.startModule(module)
          clock.setTo(2000L)
          consolidation.endModule(module)
          clock.setTo(3000L)
          consolidation.endModule(module)
        }
        moduleTimes shouldBe timesBetween(at(1000L), at(3000L))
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
      "be refused, naming the run's module" in {
        val consolidation = started()
        val feeds = mutable.ArrayBuffer.empty[RunFeed]
        consolidation.addRun(module)(feed => feeds += feed)
        the[IllegalStateException] thrownBy feeds.head.add("run ended completed".toRunEvent) should have message
          "the event stream of a run under core.test has ended"
      }
    }

    "told how a run's worker ended, then told the opposite" should {
      "refuse the second, naming the run's module and how its worker first ended" in {
        val feed = started().addRunOfWorker(runWithSucceededTest)
        feed.workerEnded(wroteResult = false)
        the[IllegalStateException] thrownBy feed.workerEnded(wroteResult = true) should have message
          "the worker of a run under core.test has already ended without writing its result"
      }
    }

    "told twice that a run's worker ended without writing its result" should {
      "change nothing" in {
        val endedOnce = rootAfter(_.addRunOfWorker(runWithSucceededTest).workerEnded(wroteResult = false))
        val endedTwice = rootAfter { consolidation =>
          val feed = consolidation.addRunOfWorker(runWithSucceededTest)
          feed.workerEnded(wroteResult = false)
          feed.workerEnded(wroteResult = false)
        }
        endedTwice.onlyRunOfCoreTest shouldBe endedOnce.onlyRunOfCoreTest
      }
    }

    "given a captured line after the run's event stream has ended" should {
      "show the line under the run" in {
        val output = new HumanReadableLines
        val consolidation = started()
        val feeds = mutable.ArrayBuffer.empty[RunFeed]
        consolidation.addRun(module) { feed =>
          feed.addAll(TestRunPart.Events("run started\nrun ended completed"))
          feeds += feed
        }
        feeds.head.add(CapturedLine.Stdout("late"))
        consolidation.endInto(output.uncoloured)
        output.linesWithoutSummaryLine shouldBe Vector("[core.test]", "  Run 1:", "    [stdout] late")
      }
    }
  }

  "The root a consolidation builds" when {

    "read while a run's event stream is being fed" should {
      "hold the run, built from the events fed so far" in {
        val consolidation = started()
        var suitesOfTheOpenRun = Vector.empty[String]
        consolidation.addRun(module) { feed =>
          feed.addAll(runWithSucceededTest)
          suitesOfTheOpenRun = consolidation.root.coreTest.runs.flatMap(_.assembled.eventStream.topLevelSuites.map(_.name))
        }
        suitesOfTheOpenRun shouldBe Vector("CalculatorSuite")
      }
      "give no outcome to a started test that has no closing event" in {
        val consolidation = started()
        var outcomeOfTheRunningTest = Option.empty[NodeOutcome]
        consolidation.addRun(module) { feed =>
          feed.addAll(runOfCalculatorSuiteEndingWith(Vector.empty, """test "adds": TestStarting"""))
          outcomeOfTheRunningTest = consolidation.root.nodeNamed("adds").execution.outcome
        }
        outcomeOfTheRunningTest shouldBe None
      }
      "give no outcome to a run that has not reported how it ended" in {
        val consolidation = started()
        var outcomesOfTheRuns = Vector.empty[Option[NodeOutcome]]
        consolidation.addRun(module) { feed =>
          feed.addAll(TestRunPart.Events("run started"))
          outcomesOfTheRuns = consolidation.root.coreTest.runs.map(_.outcome)
        }
        outcomesOfTheRuns shouldBe Vector(None)
      }
      "show the module as not failed while a test in the run's test structure has not run" in {
        val consolidation = started()
        var moduleFailed = Option.empty[Boolean]
        consolidation.addRun(module) { feed =>
          feed.addAll(TestRunPart.Events(runEndingWith(Vector.empty, eventLogOfSuite("CalculatorSuite", addsTest))))
          moduleFailed = Some(consolidation.root.coreTest.failed)
        }
        moduleFailed shouldBe Some(false)
      }
    }

    "one module is given a run, another is started and a third is given a failure, not in order by name" should {
      "hold each of those modules, ordered by name" in {
        val root = rootAfter { consolidation =>
          addSqrtPropSpecRun(consolidation)
          consolidation.startModule(ModuleName("app.test"))
          consolidation.addModuleFailure(ModuleName("api.test"), "api.test.compile failed")
        }
        root.modules.map(_.name) shouldBe Vector(ModuleName("api.test"), ModuleName("app.test"), module)
      }
    }

    "only output is attached to the root" should {
      "have no outcome" in {
        rootAfter(_.addRootOutput(CapturedLine.Stdout("discovering tests\n"))).outcome shouldBe None
      }
    }

    "only output is attached to a module" should {
      "give the module no outcome" in {
        rootAfter(_.addModuleOutput(module, CapturedLine.Stdout("loading samples.Noisy\n"))).coreTest.outcome shouldBe None
      }
    }

    "a module has a run that aborted, and no failure attached" should {
      "give the module no outcome" in {
        rootAfter(_.addRunOf(TestRunPart.Events("run started\nrun ended aborted"))).coreTest.outcome shouldBe None
      }
    }

    "a run aborted" should {
      "give the run the outcome aborted" in {
        runOutcomeAfter(TestRunPart.Events("run started\nrun ended aborted")) shouldBe Some(NodeOutcome.Aborted)
      }
    }

    "a run reported RunAborted, then its runEnded event recorded it as completed" should {
      "give the run no outcome" in {
        runOutcomeAfter(TestRunPart.Events("run started\nrun: RunAborted(message: \"out of memory\")\nrun ended completed")) shouldBe None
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
