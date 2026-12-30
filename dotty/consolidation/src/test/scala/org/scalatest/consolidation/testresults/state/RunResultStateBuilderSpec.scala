package org.scalatest.consolidation.testresults.state

import java.lang.ref.{ Reference, WeakReference }
import java.time.Duration
import java.time.Instant
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.consolidation.RunEvent
import org.scalatest.events.{ TestClassName, TestEvent, TestEventLogEvent, TestRunBuilder, TestRunPart }
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class RunResultStateBuilderSpec extends AnyWordSpec with should.Matchers with StateBuilders {

  private val calculatorSucceeds: String =
    """|suite "CalculatorSuite": SuiteStarting
       |test "adds": TestStarting
       |test "adds": TestSucceeded
       |test "pops": TestStarting
       |test "pops": TestSucceeded
       |suite "CalculatorSuite": SuiteCompleted"""

  private val addsLeftOpen: String =
    """|suite "CalculatorSuite": SuiteStarting
       |test "adds": TestStarting
       |suite "CalculatorSuite": SuiteCompleted"""

  private def openRun(): RunResultStateBuilder = {
    val consolidation = started()
    runOfCoreGiven(consolidation, "run: RunStarting")
  }

  private def addEventTo(run: RunResultStateBuilder): WeakReference[TestEvent] = {
    val runEvent = runEventsOf("run: RunStarting").head
    run.add(runEvent)
    runEvent.decoded match {
      case TestEventLogEvent.ScalaTestEvent(_, event) => new WeakReference(event)
      case other                                      => fail(s"expected a ScalaTest event, but it is $other")
    }
  }

  private def releasesEvents(end: (ConsolidatedTestResultStateBuilder, RunResultStateBuilder) => Unit): Boolean = {
    val consolidation = started()
    val run = consolidation.module(core).addRun(None)
    val event = addEventTo(run)
    val whileOpen = consolidation.state
    end(consolidation, run)
    val afterwards = consolidation.state
    val isReleased = (1 to 20).exists { _ =>
      System.gc()
      event.refersTo(null) || { Thread.sleep(10); false }
    }
    Seq(consolidation, run, whileOpen, afterwards).foreach(Reference.reachabilityFence)
    isReleased
  }

  "A run" when {
    "ended" should {
      "release its events" in {
        releasesEvents((_, run) => run.end()) shouldBe true
      }
      "be complete" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, "run: RunStarting").end()
        consolidation.state.onlyRunOfCoreTest.complete shouldBe true
      }
      "refuse an event" in {
        val run = openRun()
        run.end()
        an[IllegalStateException] should be thrownBy runEventsOf("run: RunStarting").foreach(run.add)
      }
      "refuse a line" in {
        val run = openRun()
        run.end()
        an[IllegalStateException] should be thrownBy run.add(stdout("late"))
      }
      "refuse a failure" in {
        val run = openRun()
        run.end()
        an[IllegalStateException] should be thrownBy run.addFailure("late")
      }
      "refuse to end again" in {
        val run = openRun()
        run.end()
        an[IllegalStateException] should be thrownBy run.end()
      }
      "refuse its worker's end" in {
        val run = openRun()
        run.end()
        an[IllegalStateException] should be thrownBy run.workerEnded(wroteResult = true)
      }
      "refuse assigned test classes" in {
        val run = openRun()
        run.end()
        an[IllegalStateException] should be thrownBy run.addAssigned(Vector(TestClassName("samples.CalculatorSuite")))
      }
    }

    "its module has ended" should {
      "release its events" in {
        releasesEvents((consolidation, _) => consolidation.module(core).end()) shouldBe true
      }
      "refuse an event" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: RunStarting")
        consolidation.module(core).end()
        an[IllegalStateException] should be thrownBy runEventsOf("run: RunStarting").foreach(run.add)
      }
      "refuse a line" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: RunStarting")
        consolidation.module(core).end()
        an[IllegalStateException] should be thrownBy run.add(stdout("late"))
      }
      "refuse a failure" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: RunStarting")
        consolidation.module(core).end()
        an[IllegalStateException] should be thrownBy run.addFailure("late")
      }
      "refuse to end" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: RunStarting")
        consolidation.module(core).end()
        an[IllegalStateException] should be thrownBy run.end()
      }
      "refuse its worker's end" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: RunStarting")
        consolidation.module(core).end()
        an[IllegalStateException] should be thrownBy run.workerEnded(wroteResult = true)
      }
      "refuse assigned test classes" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: RunStarting")
        consolidation.module(core).end()
        an[IllegalStateException] should be thrownBy run.addAssigned(Vector(TestClassName("samples.CalculatorSuite")))
      }
      "never complete" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, "run: RunStarting")
        consolidation.module(core).end()
        consolidation.state.onlyRunOfCoreTest.complete shouldBe false
      }
    }

    "its consolidation has ended" should {
      "release its events" in {
        releasesEvents((consolidation, _) => consolidation.end()) shouldBe true
      }
      "refuse an event" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: RunStarting")
        consolidation.end()
        an[IllegalStateException] should be thrownBy runEventsOf("run: RunStarting").foreach(run.add)
      }
      "refuse a line" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: RunStarting")
        consolidation.end()
        an[IllegalStateException] should be thrownBy run.add(stdout("late"))
      }
      "refuse a failure" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: RunStarting")
        consolidation.end()
        an[IllegalStateException] should be thrownBy run.addFailure("late")
      }
      "refuse to end" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: RunStarting")
        consolidation.end()
        an[IllegalStateException] should be thrownBy run.end()
      }
      "refuse its worker's end" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: RunStarting")
        consolidation.end()
        an[IllegalStateException] should be thrownBy run.workerEnded(wroteResult = false)
      }
      "refuse assigned test classes" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: RunStarting")
        consolidation.end()
        an[IllegalStateException] should be thrownBy run.addAssigned(Vector(TestClassName("samples.CalculatorSuite")))
      }
    }

    "its worker has ended" should {
      "accept the same end again" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, calculatorStructure, calculatorSucceeds, runCompletes)
        run.workerEnded(wroteResult = false)
        run.workerEnded(wroteResult = false)
        run.end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NoWorkerResult))
      }
      "refuse the other end" in {
        val run = openRun()
        run.workerEnded(wroteResult = true)
        an[IllegalStateException] should be thrownBy run.workerEnded(wroteResult = false)
      }
      "keep the first end when it refuses the other" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, calculatorStructure, calculatorSucceeds, runCompletes)
        run.workerEnded(wroteResult = true)
        an[IllegalStateException] should be thrownBy run.workerEnded(wroteResult = false)
        run.end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe None
      }
    }

    "given events and lines" should {
      "reuse its suites after a line is added" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, calculatorStructure)
        val earlier = consolidation.state.onlyRunOfCoreTest.suites
        run.add(stdout("captured"))
        consolidation.state.onlyRunOfCoreTest.suites should be theSameInstanceAs earlier
      }
      "take its times from its first RunStarting and its first closing event" in {
        val consolidation = started(clockAt(5000L))
        runOfCoreGiven(
          consolidation,
          """|run: RunStarting(timeStamp: 100, testCount: 2)
             |run: RunCompleted(timeStamp: 350, duration: 240)
             |run: RunAborted(timeStamp: 400)""".stripMargin
        )
        val run = consolidation.state.onlyRunOfCoreTest
        (run.duration, run.reportedDuration) shouldBe ((TimeRange(at(100L), at(350L)), Some(Duration.ofMillis(240L))))
      }
      "hold how it reported that it started" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, "run: RunStarting(timeStamp: 100, testCount: 2)")
        consolidation.state.onlyRunOfCoreTest.start.map(start => (start.at, start.testCount)) shouldBe at(100L).map((_, 2))
      }
      "hold its messages and captured lines in the order in which they arrived" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, """run: InfoProvided(message: "starting")""")
        run.add(stdout("captured"))
        consolidation.state.onlyRunOfCoreTest.output shouldBe
          Vector(RunOutput.Provided(Message(MessageKind.Info, "starting", Instant.EPOCH, None, None, "main")), RunOutput.Captured(stdout("captured")))
      }
      "have a test result once a test has reported one" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, """test "adds": TestStarting""", """test "adds": TestSucceeded""")
        consolidation.state.onlyRunOfCoreTest.hasTestResult shouldBe true
      }
    }

    "given failures" should {
      "hold them in the order in which they were added, and give none to its module" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, runCompletes)
        run.addFailure("the event log could not be read")
        run.addFailure("the worker could not be run")
        val module = consolidation.state.coreTest
        (module.runs.map(_.failures), module.attachments.failures) shouldBe
          ((Vector(Vector("the event log could not be read", "the worker could not be run")), Vector.empty))
      }
    }

    "given discovery events" should {
      "have no discovery where it reported none" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, "run: RunStarting")
        consolidation.state.onlyRunOfCoreTest.discovery shouldBe None
      }
      "have a discovery with no end where discovery has started and not completed" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, "run: DiscoveryStarting(timeStamp: 10)")
        consolidation.state.onlyRunOfCoreTest.discovery shouldBe Some(TimeRange(at(10L), None))
      }
      "have a discovery with its start and end where discovery has completed" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, "run: DiscoveryStarting(timeStamp: 10)", "run: DiscoveryCompleted(timeStamp: 30)")
        consolidation.state.onlyRunOfCoreTest.discovery shouldBe Some(TimeRange(at(10L), at(30L)))
      }
      "keep a state taken before discovery completed without an end" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: DiscoveryStarting(timeStamp: 10)")
        val takenBeforeCompletion = consolidation.state
        runEventsOf("run: DiscoveryCompleted(timeStamp: 30)").foreach(run.add)
        takenBeforeCompletion.onlyRunOfCoreTest.discovery shouldBe Some(TimeRange(at(10L), None))
      }
      "have no discovery where discovery completed without starting" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, "run: DiscoveryCompleted(timeStamp: 30)")
        consolidation.state.onlyRunOfCoreTest.discovery shouldBe None
      }
    }

    "assigned test classes" should {
      "have run none of them where no suite of its events has one of their classes" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, calculatorStructure)
        run.addAssigned(Vector(TestClassName("samples.StackSuite")))
        consolidation.state.onlyRunOfCoreTest.ranNoneOfItsAssignedTestClasses shouldBe true
      }
      "have run some of them where a suite of its events has one of their classes" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, calculatorStructure)
        run.addAssigned(Vector(TestClassName("samples.StackSuite"), TestClassName("samples.CalculatorSuite")))
        consolidation.state.onlyRunOfCoreTest.ranNoneOfItsAssignedTestClasses shouldBe false
      }
      "have run some of them if it started on one of them and reported no suite" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, """test class "samples.StackSuite" starting""")
        run.addAssigned(Vector(TestClassName("samples.StackSuite")))
        consolidation.state.onlyRunOfCoreTest.ranNoneOfItsAssignedTestClasses shouldBe false
      }
      "have run some of them if a suite was built from one of them, even without a report that the run started on it" in {
        val consolidation = started()
        val run = consolidation.module(core).addRun(None)
        val wrapperStructure =
          Vector("structure", """  suite "RetryingSuite", class "samples.RetryingSuite", test class "samples.StackSuite"""").mkString("\n")
        TestRunBuilder.build(TestRunPart.Events(wrapperStructure)).events.foreach(built => run.add(RunEvent.of(built.event)))
        run.addAssigned(Vector(TestClassName("samples.StackSuite")))
        consolidation.state.onlyRunOfCoreTest.ranNoneOfItsAssignedTestClasses shouldBe false
      }
    }

    "it halted on a failure" should {
      "list the test classes that it recorded as not run, in order of class name and without duplicates" in {
        val consolidation = started()
        runOfCoreGiven(
          consolidation,
          """|run halted on failure
             |test class "samples.StackSuite" not run
             |test class "samples.QueueSuite" not run
             |test class "samples.StackSuite" not run"""
        )
        consolidation.state.onlyRunOfCoreTest.testClassesNotRun shouldBe Vector(TestClassName("samples.QueueSuite"), TestClassName("samples.StackSuite"))
      }
    }

    "it did not record a test class as not run" should {
      "not list any test class as not run, even if one of its suites did not start" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, runCompletes).end()
        consolidation.state.onlyRunOfCoreTest.testClassesNotRun shouldBe empty
      }
    }

    "its outcome is decided" should {
      "be aborted with cause not ended where its module ended before it, whatever it reported" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, """run: RunAborted(message: "out of memory")""")
        consolidation.module(core).end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NotEnded))
      }
      "be aborted with cause not ended where the consolidation ended before it" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, calculatorSucceeds, runCompletes)
        consolidation.end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NotEnded))
      }
      "keep the events it reported where it is aborted with cause not ended" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, "run: RunStarting(timeStamp: 100)", """run: RunAborted(message: "out of memory", timeStamp: 300)""")
        consolidation.end()
        consolidation.state.onlyRunOfCoreTest.duration shouldBe TimeRange(at(100L), at(300L))
      }
      "be aborted as reported before it has ended" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, """run: RunAborted(message: "out of memory")""")
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.Reported(Some("out of memory"), None)))
      }
      "be stopped as reported before it has ended" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, "run: RunStopped")
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Stopped)
      }
      "take its first closing event's outcome" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, "run: RunStopped", """run: RunAborted(message: "out of memory")""").end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Stopped)
      }
      "be aborted as reported, not for its worker writing no result" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, """run: RunAborted(message: "out of memory")""")
        run.workerEnded(wroteResult = false)
        run.end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.Reported(Some("out of memory"), None)))
      }
      "be aborted as reported with no message where its event stream recorded the abort with no closing event" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, "run ended aborted").end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.Reported(None, None)))
      }
      "have no outcome where it ended with a RunCompleted and no runEnded" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, calculatorSucceeds, "run: RunCompleted").end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe None
      }
      "be aborted with cause run not ended where it ended without recording how" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, calculatorSucceeds).end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.RunNotEnded))
      }
      "be aborted with cause no worker result where it completed and its worker wrote no result" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, calculatorStructure, calculatorSucceeds, runCompletes)
        run.workerEnded(wroteResult = false)
        run.end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NoWorkerResult))
      }
      "be aborted with cause node not closed where it completed with a test left without a closing event" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, addsLeftOpen, runCompletes).end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NodeNotClosed))
      }
      "be aborted with cause no worker result before cause node not closed" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, calculatorStructure, addsLeftOpen, runCompletes)
        run.workerEnded(wroteResult = false)
        run.end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NoWorkerResult))
      }
      "have no outcome where it completed, its worker wrote its result and every node closed" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, calculatorStructure, calculatorSucceeds, runCompletes)
        run.workerEnded(wroteResult = true)
        run.end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe None
      }
      "have no outcome where it completed and nothing recorded its worker's end" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, calculatorSucceeds, runCompletes).end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe None
      }
      "have no outcome before it has ended, where it reported nothing abnormal" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, addsLeftOpen)
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe None
      }
      "be aborted with cause failure attached where it completed and a failure is attached" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, calculatorStructure, calculatorSucceeds, runCompletes)
        run.addFailure("the event log could not be read")
        run.end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.FailureAttached))
      }
      "be aborted with cause failure attached before it has ended, where it reported nothing abnormal" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, addsLeftOpen).addFailure("the event log could not be read")
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.FailureAttached))
      }
      "be stopped as reported, though a failure is attached" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: RunStopped")
        run.addFailure("the event log could not be read")
        run.end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Stopped)
      }
      "be aborted as reported, though a failure is attached" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, """run: RunAborted(message: "out of memory")""")
        run.addFailure("the event log could not be read")
        run.end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.Reported(Some("out of memory"), None)))
      }
      "be aborted with cause not ended where its module ended before it, though a failure is attached" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, runCompletes).addFailure("the event log could not be read")
        consolidation.module(core).end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NotEnded))
      }
      for (
        (causeName, cause, events, wroteResult) <- Vector(
          ("run not ended", AbortCause.RunNotEnded, Vector(calculatorStructure, calculatorSucceeds), true),
          ("no worker result", AbortCause.NoWorkerResult, Vector(calculatorStructure, calculatorSucceeds, runCompletes), false),
          ("node not closed", AbortCause.NodeNotClosed, Vector(calculatorStructure, addsLeftOpen, runCompletes), true)
        )
      ) {
        s"be aborted with cause $causeName, though a failure is attached" in {
          val consolidation = started()
          val run = runOfCoreGiven(consolidation, events*)
          run.workerEnded(wroteResult)
          run.addFailure("the event log could not be read")
          run.end()
          consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(cause))
        }
      }
    }
  }
}
