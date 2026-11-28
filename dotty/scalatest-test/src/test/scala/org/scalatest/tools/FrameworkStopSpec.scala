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
  }

  // StopOnFailure requests a stop when the suite's first test, a, fails.
  private val stoppingSuite = classOf[org.scalatest.samples.StopSuite].getName
  private val laterSuite = classOf[samples.AddSuite].getName
  private val otherSuite = classOf[samples.SqrtPropSpec].getName

  private def finishedRunOf(suiteClassNames: String*): FinishedRun = {
    val (reported, summary) = RunRecordingReporter.eventsReportedAlongside {
      val runner = frameworkRunner(List("-C", classOf[RunRecordingReporter].getName))
      val executed = Try(executeInOrder(runner, suiteClassNames))
      val summary = runner.done()
      executed.get
      summary
    }
    FinishedRun(reported, summary)
  }

  "A build tool's run" when {

    "a test of its first suite requests a stop" should {

      "start none of the suites after that suite" in {
        val run = finishedRunOf(stoppingSuite, laterSuite)
        run.startedSuites shouldBe Vector(stoppingSuite)
        run.startedTests shouldBe Vector("a")
      }

      "still complete the suite whose test requested the stop" in {
        finishedRunOf(stoppingSuite, laterSuite).completedSuites shouldBe Vector(stoppingSuite)
      }

      "close with RunStopped, carrying the run's duration and the summary of what it ran" in {
        finishedRunOf(stoppingSuite, laterSuite).closingRunEvents match {
          case Vector(stopped: RunStopped) =>
            stopped.duration shouldBe defined
            stopped.summary.map(summary => (summary.testsFailedCount, summary.testsSucceededCount, summary.suitesCompletedCount)) shouldBe
              Some((1, 0, 1))
          case other => fail(s"expected the run to close with RunStopped alone, but it closed with $other")
        }
      }

      "return the summary of a stopped run from done" in {
        finishedRunOf(stoppingSuite, laterSuite).summary should include("Run stopped after")
      }
    }

    "none of its tests requests a stop" should {

      "start every suite and close with RunCompleted" in {
        val run = finishedRunOf(laterSuite, otherSuite)
        run.startedSuites shouldBe Vector(laterSuite, otherSuite)
        run.closingRunEvents.map(_.getClass) shouldBe Vector(classOf[RunCompleted])
      }
    }

    "it follows a run that a test stopped" should {

      "start every suite and close with RunCompleted" in {
        finishedRunOf(stoppingSuite)
        val run = finishedRunOf(laterSuite, otherSuite)
        run.startedSuites shouldBe Vector(laterSuite, otherSuite)
        run.closingRunEvents.map(_.getClass) shouldBe Vector(classOf[RunCompleted])
      }
    }
  }
}
