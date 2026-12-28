package org.scalatest.tools

import org.scalatest.DoNotDiscover
import org.scalatest.events.Event
import org.scalatest.events.RunAborted
import org.scalatest.events.RunCompleted
import org.scalatest.events.RunStopped
import org.scalatest.events.SuiteCompleted
import org.scalatest.events.SuiteStarting
import org.scalatest.events.TestClassName
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestStarting
import org.scalatest.events.TestSucceeded
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers
import sbt.testing.Event as BuildToolEvent
import sbt.testing.Status as BuildToolStatus

final class FrameworkStopSpec extends AnyFreeSpec with Matchers with TestEventLogRuns {

  import FrameworkStopSpec.*

  private final case class FinishedRun(reported: Vector[Event], summary: String) {

    def startedSuites: Vector[String] = reported.collect { case starting: SuiteStarting => starting.suiteClassName }.flatten

    def completedSuites: Vector[String] = reported.collect { case completed: SuiteCompleted => completed.suiteClassName }.flatten

    def startedTests: Vector[String] = reported.collect { case starting: TestStarting => starting.testName }

    def succeededTestsOf(suiteClassName: String): Vector[String] =
      reported.collect { case succeeded: TestSucceeded if succeeded.suiteClassName.contains(suiteClassName) => succeeded.testName }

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

  private val stoppingSuite = classOf[org.scalatest.samples.StopSuite].getName
  private val laterSuite = classOf[samples.AddSuite].getName
  private val otherSuite = classOf[samples.SqrtPropSpec].getName
  private val unreadableSuite = classOf[UnreadableTagsSpec].getName

  private def finishedRunOf(withEventLog: Boolean, suiteClassNames: Seq[String]): FinishedRun = {
    val run = runByScalaTestRunner(suiteClassNames, withEventLog)
    FinishedRun(run.reported, run.summary)
  }

  private def finishedRunWithoutTheEmitterOf(suiteClassNames: String*): FinishedRun = finishedRunOf(withEventLog = false, suiteClassNames)

  private def finishedRunWithTheEmitterOf(suiteClassNames: String*): FinishedRun = finishedRunOf(withEventLog = true, suiteClassNames)

  private val haltOnFailureArguments = Seq("--worker-halt-on-failure")

  private def eventsReportedToBuildTool(suiteClassNames: String*): Vector[BuildToolEvent] = {
    val reportedEvents = Vector.newBuilder[BuildToolEvent]
    eventLogOfFrameworkRun(haltOnFailureArguments)(runner => suiteClassNames.foreach(execute(runner, _, reportedEvents += _, new RecordingLogger)))
    reportedEvents.result()
  }

  "A build tool's run with the emitter off" - {

    "where a test of its first suite requests a stop" - {

      "still runs the test of the suite after that suite" in {
        finishedRunWithoutTheEmitterOf(stoppingSuite, laterSuite).succeededTestsOf(laterSuite) shouldBe Vector("adds")
      }

      "closes with RunCompleted" in {
        finishedRunWithoutTheEmitterOf(stoppingSuite, laterSuite).closingRunEvents.map(_.getClass) shouldBe Vector(classOf[RunCompleted])
      }

      "returns the summary of a completed run from done" in {
        finishedRunWithoutTheEmitterOf(stoppingSuite, laterSuite).summary should include("Run completed in")
      }
    }
  }

  "A build tool's run with the emitter on" - {

    "where a test of its first suite requests a stop" - {

      "starts none of that suite's tests after the one that requested the stop" in {
        finishedRunWithTheEmitterOf(stoppingSuite, laterSuite).startedTests shouldBe Vector("a")
      }

      "still completes the suite whose test requested the stop" in {
        finishedRunWithTheEmitterOf(stoppingSuite, laterSuite).completedSuites shouldBe Vector(stoppingSuite)
      }

      "closes with RunStopped, carrying the run's duration" in {
        finishedRunWithTheEmitterOf(stoppingSuite, laterSuite).runStopped.duration shouldBe defined
      }

      "closes with RunStopped, carrying the run's summary" in {
        finishedRunWithTheEmitterOf(stoppingSuite, laterSuite).runStopped.summary
          .map(summary => (summary.testsFailedCount, summary.testsSucceededCount, summary.suitesCompletedCount)) shouldBe Some((1, 0, 1))
      }
    }

    "where none of its tests requests a stop" - {

      "starts every suite" in {
        finishedRunWithTheEmitterOf(laterSuite, otherSuite).startedSuites shouldBe Vector(laterSuite, otherSuite)
      }

      "closes with RunCompleted" in {
        finishedRunWithTheEmitterOf(laterSuite, otherSuite).closingRunEvents.map(_.getClass) shouldBe Vector(classOf[RunCompleted])
      }
    }

    "that follows a run that a test stopped" - {

      "starts every suite" in {
        finishedRunWithTheEmitterOf(stoppingSuite)
        finishedRunWithTheEmitterOf(laterSuite, otherSuite).startedSuites shouldBe Vector(laterSuite, otherSuite)
      }

      "closes with RunCompleted" in {
        finishedRunWithTheEmitterOf(stoppingSuite)
        finishedRunWithTheEmitterOf(laterSuite, otherSuite).closingRunEvents.map(_.getClass) shouldBe Vector(classOf[RunCompleted])
      }
    }
  }

  "A build tool's run that halts on failure" - {

    "if a test of its first suite fails" - {

      "records in its event log that each later test class did not run" in {
        val eventLog = eventLogOfFrameworkRun(haltOnFailureArguments)(executeInOrder(_, Seq(classOf[samples.FailSuite].getName, laterSuite, otherSuite)))
        eventLog.collect { case notRun: TestEventLogEvent.TestClassNotRun => notRun } shouldBe Vector(
          TestEventLogEvent.TestClassNotRun(TestClassName(laterSuite)),
          TestEventLogEvent.TestClassNotRun(TestClassName(otherSuite))
        )
      }
    }

    "if the structure of its first suite cannot be read, which closes its event log" - {

      "does not start the next suite" in {
        eventsReportedToBuildTool(unreadableSuite, laterSuite).map(_.fullyQualifiedName) should not contain laterSuite
      }

      "still reports to the build tool why that suite aborted" in {
        eventsReportedToBuildTool(unreadableSuite, laterSuite)
          .collect { case aborted if aborted.status == BuildToolStatus.Error => aborted.throwable.get.getMessage } shouldBe Vector(unreadableTagsMessage)
      }
    }
  }
}

private[tools] object FrameworkStopSpec {

  val unreadableTagsMessage: String = "the tags cannot be read"

  // The suite's run reads its tags only when it reaches a test, so a stop before then would prevent the suite from aborting.
  @DoNotDiscover
  final class UnreadableTagsSpec extends AnyFunSuite {

    override def tags: Map[String, Set[String]] = throw new IllegalStateException(unreadableTagsMessage)

    test("is never started")(succeed)
  }
}
