package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.testresults.state.NodeResultState.{ AbortCause, NotRunReason }
import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ModuleResultStateBuilderSpec extends AnyWordSpec with should.Matchers with StateBuilders {

  private def classes(names: String*): Vector[TestClassName] = names.toVector.map(TestClassName(_))

  "A module" when {
    "first used" should {
      "have no start or end time" in {
        val consolidation = started()
        consolidation.module(core)
        consolidation.state.coreTest.duration shouldBe TimeRange(None, None)
      }
      "have no outcome" in {
        val consolidation = started()
        consolidation.module(core)
        consolidation.state.coreTest.outcome shouldBe None
      }
      "refuse test classes that did not run" in {
        val module = started().module(core)
        an[IllegalStateException] should be thrownBy module.addTestClassesNotRun(classes("samples.StackSuite"))
      }
    }

    "started" should {
      "read its start time from the clock" in {
        val clock = clockAt(0L)
        val consolidation = started(clock)
        clock.setTo(1000L)
        consolidation.module(core).start()
        consolidation.state.coreTest.duration shouldBe TimeRange(at(1000L), None)
      }
      "take the later start time when started again" in {
        val clock = clockAt(0L)
        val consolidation = started(clock)
        val module = consolidation.module(core)
        clock.setTo(1000L)
        module.start()
        clock.setTo(1500L)
        module.start()
        consolidation.state.coreTest.duration shouldBe TimeRange(at(1500L), None)
      }
      "refuse to fail to start" in {
        val module = started().module(core)
        module.start()
        an[IllegalStateException] should be thrownBy module.failedToStart("the check on core.test failed")
      }
      "record neither a failure nor an end time where it is refused failing to start" in {
        val clock = clockAt(0L)
        val consolidation = started(clock)
        val module = consolidation.module(core)
        clock.setTo(1000L)
        module.start()
        clock.setTo(1800L)
        an[IllegalStateException] should be thrownBy module.failedToStart("the check on core.test failed")
        val state = consolidation.state.coreTest
        (state.duration, state.attachments.failures) shouldBe ((TimeRange(at(1000L), None), Vector.empty))
      }
      "refuse to end as not run" in {
        val module = started().module(core)
        module.start()
        an[IllegalStateException] should be thrownBy module.endAsNotRun()
      }
      "have the outcome no tests matched, and keep its start time, once recorded as having no tests matched" in {
        val clock = clockAt(0L)
        val consolidation = started(clock)
        val module = consolidation.module(core)
        clock.setTo(1000L)
        module.start()
        module.noTestsMatched()
        val state = consolidation.state.coreTest
        (state.outcome, state.duration) shouldBe ((Some(NodeResultState.NoTestsMatched), TimeRange(at(1000L), None)))
      }
    }

    "ended" should {
      "read its end time from the clock" in {
        val clock = clockAt(0L)
        val consolidation = started(clock)
        val module = consolidation.module(core)
        clock.setTo(1000L)
        module.start()
        clock.setTo(1800L)
        module.end()
        consolidation.state.coreTest.duration shouldBe TimeRange(at(1000L), at(1800L))
      }
      "be complete" in {
        val consolidation = started()
        consolidation.module(core).end()
        consolidation.state.coreTest.complete shouldBe true
      }
      "refuse to start again" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.start()
      }
      "refuse to end again" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.end()
      }
      "refuse to fail to start" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.failedToStart("the check on core.test failed")
      }
      "refuse to be recorded as having no tests matched" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.noTestsMatched()
      }
      "refuse to end as not run" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.endAsNotRun()
      }
      "refuse test classes that did not run" in {
        val module = started().module(core)
        module.start()
        module.end()
        an[IllegalStateException] should be thrownBy module.addTestClassesNotRun(classes("samples.StackSuite"))
      }
      "refuse to be ended by a fatal error" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.endedByFatalError("out of memory")
      }
      "refuse a run" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.addRun(None)
      }
      "refuse a line" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.add(stdout("late"))
      }
      "refuse a failure" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.addFailure("late")
      }
    }

    "failed to start" should {
      "read its end time from the clock and have no start time or duration" in {
        val clock = clockAt(0L)
        val consolidation = started(clock)
        val module = consolidation.module(core)
        clock.setTo(1000L)
        module.failedToStart("the check on core.test failed")
        val duration = consolidation.state.coreTest.duration
        (duration, duration.duration) shouldBe ((TimeRange(None, at(1000L)), None))
      }
      "be complete" in {
        val consolidation = started()
        consolidation.module(core).failedToStart("the check on core.test failed")
        consolidation.state.coreTest.complete shouldBe true
      }
      "attach the failure" in {
        val consolidation = started()
        consolidation.module(core).failedToStart("the check on core.test failed")
        consolidation.state.coreTest.attachments.failures shouldBe Vector("the check on core.test failed")
      }
      "be aborted with cause failure attached" in {
        val consolidation = started()
        consolidation.module(core).failedToStart("the check on core.test failed")
        consolidation.state.coreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.FailureAttached))
      }
      "stay aborted with cause failure attached once the consolidation has ended" in {
        val consolidation = started()
        consolidation.module(core).failedToStart("the check on core.test failed")
        consolidation.end()
        val module = consolidation.state.coreTest
        (module.consolidationEndedFirst, module.outcome) shouldBe ((false, Some(NodeResultState.Aborted(AbortCause.FailureAttached))))
      }
      "refuse to start" in {
        val module = started().module(core)
        module.failedToStart("the check on core.test failed")
        an[IllegalStateException] should be thrownBy module.start()
      }
      "refuse to end" in {
        val module = started().module(core)
        module.failedToStart("the check on core.test failed")
        an[IllegalStateException] should be thrownBy module.end()
      }
      "refuse to fail to start again" in {
        val module = started().module(core)
        module.failedToStart("the check on core.test failed")
        an[IllegalStateException] should be thrownBy module.failedToStart("late")
      }
      "refuse a run" in {
        val module = started().module(core)
        module.failedToStart("the check on core.test failed")
        an[IllegalStateException] should be thrownBy module.addRun(None)
      }
      "refuse a line" in {
        val module = started().module(core)
        module.failedToStart("the check on core.test failed")
        an[IllegalStateException] should be thrownBy module.add(stdout("late"))
      }
      "refuse a failure" in {
        val module = started().module(core)
        module.failedToStart("the check on core.test failed")
        an[IllegalStateException] should be thrownBy module.addFailure("late")
      }
    }

    "ended as not run" should {
      "read its end time from the clock and have no start time" in {
        val clock = clockAt(0L)
        val consolidation = started(clock)
        val module = consolidation.module(core)
        clock.setTo(1000L)
        module.endAsNotRun()
        consolidation.state.coreTest.duration shouldBe TimeRange(None, at(1000L))
      }
      "be not run, with the reason halt on failure" in {
        val consolidation = started()
        consolidation.module(core).endAsNotRun()
        consolidation.state.coreTest.outcome shouldBe Some(NodeResultState.NotRun(NotRunReason.HaltOnFailure))
      }
    }

    "given test classes that did not run" should {
      "hold them in class name order, each with the reason halt on failure" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.start()
        module.addTestClassesNotRun(classes("samples.StackSuite", "samples.CalculatorSuite"))
        module.addTestClassesNotRun(classes("samples.QueueSuite"))
        consolidation.state.coreTest.testClassesNotRun shouldBe
          classes("samples.CalculatorSuite", "samples.QueueSuite", "samples.StackSuite").map(TestClassNotRun(_, NotRunReason.HaltOnFailure))
      }
      "give each the outcome not run, which is not a failure" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.start()
        module.addTestClassesNotRun(classes("samples.StackSuite"))
        consolidation.state.coreTest.testClassesNotRun.map(notRun => (notRun.outcome, notRun.failed)) shouldBe
          Vector((NodeResultState.NotRun(NotRunReason.HaltOnFailure), false))
      }
      "hold a class once where it is added twice" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.start()
        module.addTestClassesNotRun(classes("samples.StackSuite"))
        module.addTestClassesNotRun(classes("samples.StackSuite"))
        consolidation.state.coreTest.testClassesNotRun.map(_.className) shouldBe classes("samples.StackSuite")
      }
      "stay open, with no run and no outcome" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.start()
        module.addTestClassesNotRun(classes("samples.StackSuite"))
        val state = consolidation.state.coreTest
        (state.runs, state.complete, state.outcome) shouldBe ((Vector.empty, false, None))
      }
    }

    "ended by a fatal error" should {
      "attach the failure and end, keeping its start time" in {
        val clock = clockAt(0L)
        val consolidation = started(clock)
        val module = consolidation.module(core)
        clock.setTo(1000L)
        module.start()
        clock.setTo(1800L)
        module.endedByFatalError("out of memory")
        val state = consolidation.state.coreTest
        (state.attachments.failures, state.duration) shouldBe ((Vector("out of memory"), TimeRange(at(1000L), at(1800L))))
      }
      "attach the failure and end where it has not started" in {
        val clock = clockAt(0L)
        val consolidation = started(clock)
        clock.setTo(1800L)
        consolidation.module(core).endedByFatalError("out of memory")
        val state = consolidation.state.coreTest
        (state.attachments.failures, state.duration) shouldBe ((Vector("out of memory"), TimeRange(None, at(1800L))))
      }
    }

    "recorded as having no tests matched" should {
      "have the outcome no tests matched" in {
        val consolidation = started()
        consolidation.module(core).noTestsMatched()
        consolidation.state.coreTest.outcome shouldBe Some(NodeResultState.NoTestsMatched)
      }
      "not end until its caller ends it" in {
        val clock = clockAt(0L)
        val consolidation = started(clock)
        val module = consolidation.module(core)
        module.noTestsMatched()
        val recorded = consolidation.state.coreTest.duration
        clock.setTo(1000L)
        module.end()
        (recorded, consolidation.state.coreTest.duration) shouldBe ((TimeRange(None, None), TimeRange(None, at(1000L))))
      }
    }

    "its consolidation has ended" should {
      "refuse to start" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.start()
      }
      "refuse to end" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.end()
      }
      "refuse to fail to start" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.failedToStart("the check on core.test failed")
      }
      "refuse to be recorded as having no tests matched" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.noTestsMatched()
      }
      "refuse to end as not run" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.endAsNotRun()
      }
      "refuse test classes that did not run" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.start()
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.addTestClassesNotRun(classes("samples.StackSuite"))
      }
      "refuse to be ended by a fatal error" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.endedByFatalError("out of memory")
      }
      "refuse a run" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.addRun(None)
      }
      "refuse a line" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.add(stdout("late"))
      }
      "refuse a failure" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.addFailure("late")
      }
      "not be complete" in {
        val consolidation = started()
        consolidation.module(core)
        consolidation.end()
        consolidation.state.coreTest.complete shouldBe false
      }
    }

    "a failure is attached to it" should {
      "refuse to end as not run" in {
        val module = started().module(core)
        module.addFailure("the output of core.test could not be read")
        an[IllegalStateException] should be thrownBy module.endAsNotRun()
      }
    }

    "given lines and failures" should {
      "attach them in the order in which they were added" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.add(stdout("discovering"))
        module.addFailure("the tests of core.test did not start")
        module.add(stdout("done"))
        consolidation.state.coreTest.attachments shouldBe Attachments(Vector("the tests of core.test did not start"), Vector(stdout("discovering"), stdout("done")))
      }
    }

    "its outcome is decided" should {
      "be aborted with cause failure attached where a failure is attached" in {
        val consolidation = started()
        consolidation.module(core).addFailure("the tests of core.test did not start")
        consolidation.state.coreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.FailureAttached))
      }
      "have failed where a failure is attached" in {
        val consolidation = started()
        consolidation.module(core).addFailure("the tests of core.test did not start")
        consolidation.state.coreTest.failed shouldBe true
      }
      "be aborted with cause not ended where the consolidation ended before it" in {
        val consolidation = started()
        consolidation.module(core)
        consolidation.end()
        consolidation.state.coreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NotEnded))
      }
      "be aborted with cause not ended where the consolidation ended before it, whatever failure is attached" in {
        val consolidation = started()
        consolidation.module(core).addFailure("the tests of core.test did not start")
        consolidation.end()
        consolidation.state.coreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NotEnded))
      }
      "be aborted with cause failure attached where a failure is attached and no tests matched" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.noTestsMatched()
        module.addFailure("the output of core.test could not be read")
        consolidation.state.coreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.FailureAttached))
      }
      "be aborted with cause not ended where the consolidation ended before it and no tests matched" in {
        val consolidation = started()
        consolidation.module(core).noTestsMatched()
        consolidation.end()
        consolidation.state.coreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NotEnded))
      }
      "be not run where it ended as not run and no tests matched" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.noTestsMatched()
        module.endAsNotRun()
        consolidation.state.coreTest.outcome shouldBe Some(NodeResultState.NotRun(NotRunReason.HaltOnFailure))
      }
      "record that the consolidation ended first" in {
        val consolidation = started()
        consolidation.module(core)
        consolidation.end()
        consolidation.state.coreTest.consolidationEndedFirst shouldBe true
      }
      "have no outcome where it ended before the consolidation with no failure attached" in {
        val consolidation = started()
        consolidation.module(core).end()
        consolidation.end()
        consolidation.state.coreTest.outcome shouldBe None
      }
      "not roll up an outcome from its runs" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addRun(None).end()
        module.end()
        consolidation.state.coreTest.outcome shouldBe None
      }
    }

    "given runs" should {
      "number runs without a worker first, then by fork group, then by worker index" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addRun(Some(workerAt(1, 0)))
        module.addRun(Some(workerAt(0, 1)))
        module.addRun(None)
        module.addRun(Some(workerAt(0, 0)))
        consolidation.state.coreTest.runs.map(run => (run.number.value, run.worker)) shouldBe
          Vector((1, None), (2, Some(workerAt(0, 0))), (3, Some(workerAt(0, 1))), (4, Some(workerAt(1, 0))))
      }
      "number runs that tie in the order in which they were added" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addRun(Some(workerAt(0, 0))).add(stdout("first"))
        module.addRun(Some(workerAt(0, 0))).add(stdout("second"))
        consolidation.state.coreTest.runs.map(_.output) shouldBe
          Vector(Vector(RunOutput.Captured(stdout("first"))), Vector(RunOutput.Captured(stdout("second"))))
      }
      "renumber an earlier run where a run added later comes before it" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addRun(Some(workerAt(0, 1))).add(stdout("added first"))
        val earlier = consolidation.state
        module.addRun(Some(workerAt(0, 0)))
        val renumbered = consolidation.state.coreTest.runs.find(_.output.nonEmpty).map(_.number.value)
        (earlier.onlyRunOfCoreTest.number.value, renumbered) shouldBe ((1, Some(2)))
      }
    }
  }
}
