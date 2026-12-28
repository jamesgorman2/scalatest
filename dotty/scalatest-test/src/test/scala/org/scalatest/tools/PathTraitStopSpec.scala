package org.scalatest.tools

import org.scalatest.Args
import org.scalatest.Assertions
import org.scalatest.DoNotDiscover
import org.scalatest.Reporter
import org.scalatest.ScalaTestStatefulStatus
import org.scalatest.Status
import org.scalatest.Stopper
import org.scalatest.SucceededStatus
import org.scalatest.Suite
import org.scalatest.Suites
import org.scalatest.events.Event
import org.scalatest.events.SuiteStarting
import org.scalatest.events.TestFailed
import org.scalatest.events.TestIgnored
import org.scalatest.events.TestSucceeded
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.freespec.PathAnyFreeSpec
import org.scalatest.funspec.PathAnyFunSpec
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

final class PathTraitStopSpec extends AnyFreeSpec with Matchers {

  import PathTraitStopSpec.*

  private final case class StoppedRun(reported: Vector[Event]) {

    def startedSuites: Vector[String] = reported.collect { case starting: SuiteStarting => starting.suiteId }

    def results: Vector[(String, String)] = resultsIn(reported)

    def resultsOf(suite: Suite): Vector[(String, String)] =
      resultsIn(reported.filter {
        case succeeded: TestSucceeded => succeeded.suiteId == suite.suiteId
        case failed: TestFailed => failed.suiteId == suite.suiteId
        case ignored: TestIgnored => ignored.suiteId == suite.suiteId
        case _ => false
      })

    private def resultsIn(events: Vector[Event]): Vector[(String, String)] =
      events.collect {
        case succeeded: TestSucceeded => succeeded.testName -> "succeeded"
        case failed: TestFailed => failed.testName -> "failed"
        case ignored: TestIgnored => ignored.testName -> "ignored"
      }
  }

  private def runAndHaltOnFailure(suite: Suite): StoppedRun = {
    val stopper = Stopper.default
    val eventLog = new InMemoryEventLog
    eventLog.emitter.enableHaltOnFailure(stopper)
    val reporter = new RecordingReporter
    run(suite, Args(reporter, stopper), Some(eventLog.emitter))
    StoppedRun(reporter.events)
  }

  private def runWithoutEmitterAndStopOnFailure(suite: Suite): StoppedRun = {
    val stopper = Stopper.default
    val recording = new RecordingReporter
    val stoppingReporter = new Reporter {
      def apply(event: Event): Unit = {
        recording(event)
        event match {
          case _: TestFailed => stopper.requestStop()
          case _ => ()
        }
      }
    }
    run(suite, Args(stoppingReporter, stopper), None)
    StoppedRun(recording.events)
  }

  private def run(suite: Suite, args: Args, emitter: Option[TestEventLogEmitter]): Unit =
    new SuiteRunner(suite, args, new ScalaTestStatefulStatus, TestEventLogHandOff.none, TestEventLogEmitter.startOfTopLevelSuiteFor(emitter)).run()

  private val pathTraits: Seq[(String, () => Suite)] = Seq(
    "PathAnyFunSpec" -> (() => new FailingPathFunSpec),
    "PathAnyFreeSpec" -> (() => new FailingPathFreeSpec)
  )

  pathTraits.foreach { (pathTrait, newSuite) =>
    s"A suite of $pathTrait" - {

      "with the emitter on, reports the results of all its tests even if one of them halts the run" in {
        runAndHaltOnFailure(newSuite()).results shouldBe Vector(
          "fails first" -> "failed",
          "succeeds" -> "succeeded",
          "is ignored" -> "ignored",
          "in a scope fails later" -> "failed"
        )
      }

      "with the emitter on, does not start if an earlier suite in the same outer suite has halted the run" in {
        val outerSuite = new Suites(new FailingSuite, newSuite())
        runAndHaltOnFailure(outerSuite).startedSuites shouldBe Vector(outerSuite.suiteId, classOf[FailingSuite].getName)
      }

      "with the emitter on, reports the results of all its tests if its outer suite runs it on a new thread after a stop" in {
        val nested = newSuite()
        runAndHaltOnFailure(new SuitesOnNewThreads(new FailingSuite, nested)).resultsOf(nested) shouldBe Vector(
          "fails first" -> "failed",
          "succeeds" -> "succeeded",
          "is ignored" -> "ignored",
          "in a scope fails later" -> "failed"
        )
      }

      "with the emitter off, does not report any more results after a stop" in {
        runWithoutEmitterAndStopOnFailure(newSuite()).results shouldBe Vector("fails first" -> "failed")
      }
    }
  }
}

private[tools] object PathTraitStopSpec {

  @DoNotDiscover
  final class FailingPathFunSpec extends PathAnyFunSpec {

    it("fails first")(Assertions.fail("halts the run"))

    it("succeeds") {}

    ignore("is ignored") {}

    describe("in a scope") {
      it("fails later")(Assertions.fail("after the run has halted"))
    }
  }

  @DoNotDiscover
  final class FailingPathFreeSpec extends PathAnyFreeSpec {

    "fails first" in Assertions.fail("halts the run")

    "succeeds" in {}

    "is ignored" ignore {}

    "in a scope" - {
      "fails later" in Assertions.fail("after the run has halted")
    }
  }

  @DoNotDiscover
  final class SuitesOnNewThreads(suites: Suite*) extends Suites(suites*) {

    override protected def runNestedSuites(args: Args): Status = {
      suites.foreach { suite =>
        val thread = new Thread(() => { suite.run(None, args); () })
        thread.start()
        thread.join()
      }
      SucceededStatus
    }
  }

  @DoNotDiscover
  final class FailingSuite extends AnyFunSuite {

    test("fails")(Assertions.fail("halts the run"))
  }
}
