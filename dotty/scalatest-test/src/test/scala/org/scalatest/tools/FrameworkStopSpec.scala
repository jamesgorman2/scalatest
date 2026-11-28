package org.scalatest.tools

import org.scalatest.events.Event
import org.scalatest.events.RunAborted
import org.scalatest.events.RunCompleted
import org.scalatest.events.RunStopped
import org.scalatest.events.SuiteCompleted
import org.scalatest.events.SuiteStarting
import org.scalatest.events.TestStarting
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import scala.util.Try

final class FrameworkStopSpec extends AnyWordSpec with Matchers with TestEventLogRuns {

  private final case class FinishedRun(reported: Vector[Event], summary: String) {

    def startedSuites: Vector[String] = reported.collect { case starting: SuiteStarting => starting.suiteClassName }.flatten

    def completedSuites: Vector[String] = reported.collect { case completed: SuiteCompleted => completed.suiteClassName }.flatten

    def startedTests: Vector[String] = reported.collect { case starting: TestStarting => starting.testName }

    def closingRunEvents: Vector[Event] =
      reported.collect {
        case completed: RunCompleted => completed
        case stopped: RunStopped => stopped
        case aborted: RunAborted => aborted
      }

    def runStopped: RunStopped =
      closingRunEvents match {
        case Vector(stopped: RunStopped) => stopped
        case other => fail(s"expected the run to close with RunStopped alone, but it closed with $other")
      }
  }

  // StopSuite mixes in StopOnFailure, so its failing first test, "a", requests a stop.
  private val stoppingSuite = classOf[org.scalatest.samples.StopSuite].getName
  private val laterSuite = classOf[samples.AddSuite].getName
  private val otherSuite = classOf[samples.SqrtPropSpec].getName

  private def finishedRunOf(arguments: Seq[String], suiteClassNames: String*): FinishedRun = {
    val (reported, summary) = RunRecordingReporter.eventsReportedAlongside {
      val runner = frameworkRunner(arguments ++ List("-C", classOf[RunRecordingReporter].getName))
      val executed = Try(executeInOrder(runner, suiteClassNames))
      val summary = runner.done()
      executed.get
      summary
    }
    FinishedRun(reported, summary)
  }

  private def finishedRunWithoutTheEmitterOf(suiteClassNames: String*): FinishedRun = finishedRunOf(Nil, suiteClassNames*)

  private def finishedRunWithTheEmitterOf(suiteClassNames: String*): FinishedRun = {
    thisProcess
    TemporaryEventLog.in(eventLogFile => finishedRunOf(runnerArgument(eventLogFile), suiteClassNames*))
  }

  "A build tool's run with the emitter off" when {

    "a test of its first suite requests a stop" should {

      "still start the suites after that suite" in {
        finishedRunWithoutTheEmitterOf(stoppingSuite, laterSuite).startedSuites shouldBe Vector(stoppingSuite, laterSuite)
      }

      "close with RunCompleted" in {
        finishedRunWithoutTheEmitterOf(stoppingSuite, laterSuite).closingRunEvents.map(_.getClass) shouldBe Vector(classOf[RunCompleted])
      }

      "return the summary of a completed run from done" in {
        finishedRunWithoutTheEmitterOf(stoppingSuite, laterSuite).summary should include("Run completed in")
      }
    }
  }

  "A build tool's run with the emitter on" when {

    "a test of its first suite requests a stop" should {

      "start none of the suites after that suite" in {
        finishedRunWithTheEmitterOf(stoppingSuite, laterSuite).startedSuites shouldBe Vector(stoppingSuite)
      }

      "start none of that suite's tests after the one that requested the stop" in {
        finishedRunWithTheEmitterOf(stoppingSuite, laterSuite).startedTests shouldBe Vector("a")
      }

      "still complete the suite whose test requested the stop" in {
        finishedRunWithTheEmitterOf(stoppingSuite, laterSuite).completedSuites shouldBe Vector(stoppingSuite)
      }

      "close with RunStopped, carrying the run's duration" in {
        finishedRunWithTheEmitterOf(stoppingSuite, laterSuite).runStopped.duration shouldBe defined
      }

      "close with RunStopped, carrying the run's summary" in {
        finishedRunWithTheEmitterOf(stoppingSuite, laterSuite).runStopped.summary
          .map(summary => (summary.testsFailedCount, summary.testsSucceededCount, summary.suitesCompletedCount)) shouldBe Some((1, 0, 1))
      }
    }

    "none of its tests requests a stop" should {

      "start every suite" in {
        finishedRunWithTheEmitterOf(laterSuite, otherSuite).startedSuites shouldBe Vector(laterSuite, otherSuite)
      }

      "close with RunCompleted" in {
        finishedRunWithTheEmitterOf(laterSuite, otherSuite).closingRunEvents.map(_.getClass) shouldBe Vector(classOf[RunCompleted])
      }
    }

    "it follows a run that a test stopped" should {

      "start every suite" in {
        finishedRunWithTheEmitterOf(stoppingSuite)
        finishedRunWithTheEmitterOf(laterSuite, otherSuite).startedSuites shouldBe Vector(laterSuite, otherSuite)
      }

      "close with RunCompleted" in {
        finishedRunWithTheEmitterOf(stoppingSuite)
        finishedRunWithTheEmitterOf(laterSuite, otherSuite).closingRunEvents.map(_.getClass) shouldBe Vector(classOf[RunCompleted])
      }
    }
  }
}
