package org.scalatest.consolidation.testresults.state

import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class FailureCallbackSpec extends AnyWordSpec with should.Matchers with StateBuilders with ModuleRuns {

  private val addsStarts: String =
    """|suite "CalculatorSuite": SuiteStarting
       |test "adds": TestStarting"""

  private def callsDuring(consolidation: ConsolidatedTestResultStateBuilder)(write: => Unit): Int = {
    val calls = new AtomicInteger
    consolidation.onFailure(() => calls.incrementAndGet())
    write
    calls.get
  }

  /** How many calls the last event makes, in a run that stays open. */
  private def callsDuringTheLastEventOf(notations: String*): Int = {
    val consolidation = started()
    val run = consolidation.module(core).addRun(None)
    val events = runEventsOf(notations*)
    events.init.foreach(run.add)
    callsDuring(consolidation)(run.add(events.last))
  }

  "The function to call at each failure" should {
    for (
      (failure, notation) <- Vector(
        ("a test failed", """test "adds": TestFailed"""),
        ("a test was canceled", """test "adds": TestCanceled"""),
        ("a suite aborted", """suite "CalculatorSuite": SuiteAborted"""),
        ("the run stopped", "run: RunStopped"),
        ("the run aborted", "run: RunAborted"),
        ("the run ended stopped, with no closing event", "run ended stopped"),
        ("the run ended aborted, with no closing event", "run ended aborted")
      )
    ) {
      s"be called as an event reports that $failure" in {
        callsDuringTheLastEventOf(addsStructure, addsStarts, notation) shouldBe 1
      }
    }

    "be called as a failure is attached to the root" in {
      val consolidation = started()
      callsDuring(consolidation)(consolidation.addFailure("the evaluation of the tests failed")) shouldBe 1
    }
    "be called as a failure is attached to a module" in {
      val consolidation = started()
      callsDuring(consolidation)(consolidation.module(core).addFailure("the tests of core.test did not start")) shouldBe 1
    }
    "be called as a failure is attached to a run" in {
      val consolidation = started()
      val run = runOfCoreGiven(consolidation, "run: RunStarting")
      callsDuring(consolidation)(run.addFailure("the event log could not be read")) shouldBe 1
    }
    "be called as a module fails to start" in {
      val consolidation = started()
      callsDuring(consolidation)(consolidation.module(core).failedToStart("the check on core.test failed")) shouldBe 1
    }
    "be called as a run ends without a closing event" in {
      val consolidation = started()
      val run = runOfCoreGiven(consolidation, "run: RunStarting")
      callsDuring(consolidation)(run.end()) shouldBe 1
    }
    "be called as a run whose worker wrote no result ends, but not as the worker ends" in {
      val consolidation = started()
      val run = runOfCoreGiven(consolidation, completedRunWhereAddsEndedWith("TestSucceeded")*)
      val callsAsTheWorkerEnds = callsDuring(consolidation)(run.workerEnded(wroteResult = false))
      (callsAsTheWorkerEnds, callsDuring(consolidation)(run.end())) shouldBe ((0, 1))
    }
    "be called as a module ends before its run" in {
      val consolidation = started()
      runOfCoreGiven(consolidation, completedRunWhereAddsEndedWith("TestSucceeded")*)
      callsDuring(consolidation)(consolidation.module(core).end()) shouldBe 1
    }
    "be called as a module with an open run ends as not run" in {
      val consolidation = started()
      runOfCoreGiven(consolidation, "run: RunStarting")
      callsDuring(consolidation)(consolidation.module(core).endAsNotRun()) shouldBe 1
    }

    "not be called as an event reports that a suite aborted, where the suite is not a node of the run" in {
      callsDuringTheLastEventOf("run: SuiteAborted") shouldBe 0
    }
    "not be called as an event reports that the run aborted, where the run has already completed" in {
      callsDuringTheLastEventOf("run: RunCompleted", "run: RunAborted") shouldBe 0
    }
    "not be called as a run and its module end with nothing missing, though another module has failed" in {
      val consolidation = started()
      consolidation.module(api).addFailure("the tests of api.test did not start")
      val run = runOfCoreGiven(consolidation, completedRunWhereAddsEndedWith("TestSucceeded")*)
      callsDuring(consolidation) {
        run.end()
        consolidation.module(core).end()
      } shouldBe 0
    }
    "not be called by a write that cannot fail a node, though its module has failed" in {
      val consolidation = started()
      val module = consolidation.module(core)
      module.addFailure("the output of core.test could not be read")
      callsDuring(consolidation)(module.add(stdout("done"))) shouldBe 0
    }
    "not be called as the consolidation ends before a module" in {
      val consolidation = started()
      consolidation.module(core)
      callsDuring(consolidation)(consolidation.end()) shouldBe 0
    }
    "not be called once another function has replaced it" in {
      val consolidation = started()
      callsDuring(consolidation) {
        consolidation.onFailure(() => ())
        consolidation.addFailure("the evaluation of the tests failed")
      } shouldBe 0
    }

    "be able to read the failure that it is called for, and to write to the consolidation" in {
      val consolidation = started()
      @volatile var failedWhenCalled = Vector.empty[Boolean]
      consolidation.onFailure { () =>
        failedWhenCalled :+= consolidation.state.coreTest.failed
        consolidation.module(core).add(stdout("halting"))
      }
      runOfCoreGiven(consolidation, addsStructure, addsStarts, """test "adds": TestFailed""")
      (failedWhenCalled, consolidation.state.coreTest.attachments.output) shouldBe ((Vector(true), Vector(stdout("halting"))))
    }
    "be called again, before its first call returns, when the function itself attaches a failure" in {
      val consolidation = started()
      val calls = new AtomicInteger
      @volatile var callsAsTheFirstReturns = 0
      consolidation.onFailure { () =>
        if (calls.incrementAndGet() == 1) {
          consolidation.module(core).addFailure("the tests of core.test were halted")
          callsAsTheFirstReturns = calls.get
        }
      }
      consolidation.addFailure("the evaluation of the tests failed")
      callsAsTheFirstReturns shouldBe 2
    }
    "not keep another thread from writing while it runs" in {
      val consolidation = started()
      @volatile var writtenDuringTheCall = false
      consolidation.onFailure { () =>
        val writer = new Thread(() => consolidation.add(stdout("written by another thread")))
        writer.setDaemon(true)
        writer.start()
        writer.join(TimeUnit.SECONDS.toMillis(10))
        writtenDuringTheCall = consolidation.state.attachments.output.nonEmpty
      }
      consolidation.addFailure("the evaluation of the tests failed")
      writtenDuringTheCall shouldBe true
    }

    "not be called as a fatal error ends a module and fails its open run" in {
      val consolidation = started()
      runOfCoreGiven(consolidation, "run: RunStarting")
      val calls = callsDuring(consolidation)(consolidation.module(core).endedByFatalError("out of memory"))
      val module = consolidation.state.coreTest
      (calls, module.failed, module.complete) shouldBe ((0, true, true))
    }
    "be called at an ordinary failure after a fatal error" in {
      val consolidation = started()
      callsDuring(consolidation) {
        consolidation.module(core).endedByFatalError("out of memory")
        consolidation.module(api).addFailure("the tests of api.test did not start")
      } shouldBe 1
    }
  }
}
