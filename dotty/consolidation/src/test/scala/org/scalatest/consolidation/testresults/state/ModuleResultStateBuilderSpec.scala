package org.scalatest.consolidation.testresults.state

import org.scalatest.compatible.Assertion
import org.scalatest.consolidation.testresults.state.NodeResultState.{ AbortCause, NotRunReason }
import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ModuleResultStateBuilderSpec extends AnyWordSpec with should.Matchers with StateBuilders {

  private def classes(names: String*): Vector[TestClassName] = names.toVector.map(TestClassName(_))

  private def addEndedRunOfCore(consolidation: ConsolidatedTestResultStateBuilder, assigned: Vector[TestClassName], workerWroteResult: Boolean = true)(
    notations: String*
  ): Unit = {
    val run = runOfCoreGiven(consolidation, notations*)
    run.addAssigned(assigned)
    run.workerEnded(Option.when(workerWroteResult)(Vector.empty))
    run.end()
  }

  private def coreWithPlannedTestClass(consolidation: ConsolidatedTestResultStateBuilder): ModuleResultStateBuilder = {
    val module = consolidation.module(core)
    module.addTestClasses(classes("samples.CalculatorSuite"))
    module
  }

  /** The expected state is that of a module that was not read before the write, so it contains nothing kept from an earlier read. */
  private def assertNewStateAfter[Builder](write: Builder => Unit)(builderIn: ConsolidatedTestResultStateBuilder => Builder): Assertion = {
    val readBefore = started()
    val builderReadBefore = builderIn(readBefore)
    val earlier = readBefore.state.coreTest
    write(builderReadBefore)
    val notReadBefore = started()
    write(builderIn(notReadBefore))
    readBefore.state.coreTest shouldBe notReadBefore.state.coreTest
    readBefore.state.coreTest should not be earlier
  }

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
      "have test classes that are not known" in {
        val consolidation = started()
        consolidation.module(core)
        consolidation.state.coreTest.testClassesAreKnown shouldBe false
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
      "throw an exception if it is recorded as failed to start" in {
        val module = started().module(core)
        module.start()
        an[IllegalStateException] should be thrownBy module.failedToStart("the check on core.test failed")
      }
      "not add a failure or an end time if it is recorded as failed to start" in {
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
      "throw an exception if it is ended as not run" in {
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
      "throw an exception if it is started again" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.start()
      }
      "throw an exception if it is ended again" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.end()
      }
      "throw an exception if it is recorded as failed to start" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.failedToStart("the check on core.test failed")
      }
      "throw an exception if it is recorded as having no tests matched" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.noTestsMatched()
      }
      "throw an exception if it is ended as not run" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.endAsNotRun()
      }
      "throw an exception if planned test classes are added" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.addTestClasses(classes("samples.StackSuite"))
      }
      "throw an exception if a run is added" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.addRun(None)
      }
      "throw an exception if a line is added" in {
        val module = started().module(core)
        module.end()
        an[IllegalStateException] should be thrownBy module.add(stdout("late"))
      }
      "throw an exception if a failure is added" in {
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
      "throw an exception if it is started" in {
        val module = started().module(core)
        module.failedToStart("the check on core.test failed")
        an[IllegalStateException] should be thrownBy module.start()
      }
      "throw an exception if it is ended" in {
        val module = started().module(core)
        module.failedToStart("the check on core.test failed")
        an[IllegalStateException] should be thrownBy module.end()
      }
      "throw an exception if it is recorded as failed to start again" in {
        val module = started().module(core)
        module.failedToStart("the check on core.test failed")
        an[IllegalStateException] should be thrownBy module.failedToStart("late")
      }
      "throw an exception if a run is added" in {
        val module = started().module(core)
        module.failedToStart("the check on core.test failed")
        an[IllegalStateException] should be thrownBy module.addRun(None)
      }
      "throw an exception if a line is added" in {
        val module = started().module(core)
        module.failedToStart("the check on core.test failed")
        an[IllegalStateException] should be thrownBy module.add(stdout("late"))
      }
      "throw an exception if a failure is added" in {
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

    "given planned test classes" should {
      "have test classes that are known, even if it was given an empty list" in {
        val consolidation = started()
        consolidation.module(core).addTestClasses(Vector.empty)
        consolidation.state.coreTest.testClassesAreKnown shouldBe true
      }
      "list as waiting, in order of class name, those that no run started on or reported as a suite" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addTestClasses(
          classes("samples.StackSuite", "samples.CalculatorSuite", "samples.LedgerSuite", "samples.QueueSuite", "samples.InvoiceSuite")
        )
        addEndedRunOfCore(consolidation, assigned = classes("samples.InvoiceSuite", "samples.StackSuite"))(
          """test class "samples.InvoiceSuite" starting""",
          runCompletes
        )
        runOfCoreGiven(consolidation, calculatorStructure, """test class "samples.LedgerSuite" starting""")
        consolidation.state.coreTest.waitingTestClasses shouldBe classes("samples.QueueSuite", "samples.StackSuite")
      }
      for (
        (moment, end) <- Vector[(String, (ConsolidatedTestResultStateBuilder, ModuleResultStateBuilder) => Unit)](
          "its workers have ended" -> ((_, module) => module.workersEnded(halted = false)),
          "it has ended" -> ((_, module) => module.end()),
          "it has ended as not run" -> ((_, module) => module.endAsNotRun()),
          "the consolidation has ended" -> ((consolidation, _) => consolidation.end())
        )
      ) {
        s"list none of them as waiting once $moment, and still have test classes that are known" in {
          val consolidation = started()
          val module = consolidation.module(core)
          module.addTestClasses(classes("samples.StackSuite"))
          end(consolidation, module)
          val state = consolidation.state.coreTest
          (state.waitingTestClasses, state.testClassesAreKnown) shouldBe ((Vector.empty, true))
        }
      }
      "list those that did not run in order of class name, each with its reason" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.start()
        module.addTestClasses(classes("samples.StackSuite", "samples.CalculatorSuite"))
        module.addTestClasses(classes("samples.QueueSuite"))
        module.workersEnded(halted = true)
        consolidation.state.coreTest.testClassesNotRun shouldBe
          classes("samples.CalculatorSuite", "samples.QueueSuite", "samples.StackSuite").map(TestClassNotRun(_, NotRunReason.HaltOnFailure))
      }
      "list each with the outcome not run, which is not a failure" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.start()
        module.addTestClasses(classes("samples.StackSuite"))
        module.workersEnded(halted = true)
        consolidation.state.coreTest.testClassesNotRun.map(notRun => (notRun.outcome, notRun.failed)) shouldBe
          Vector((NodeResultState.NotRun(NotRunReason.HaltOnFailure), false))
      }
      "list a class once if it is added twice" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.start()
        module.addTestClasses(classes("samples.StackSuite"))
        module.addTestClasses(classes("samples.StackSuite"))
        module.workersEnded(halted = true)
        consolidation.state.coreTest.testClassesNotRun.map(_.className) shouldBe classes("samples.StackSuite")
      }
      "not end, and have no run and no outcome" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.start()
        module.addTestClasses(classes("samples.StackSuite"))
        module.workersEnded(halted = true)
        val state = consolidation.state.coreTest
        (state.runs, state.complete, state.outcome) shouldBe ((Vector.empty, false, None))
      }
      "list none of them as not run until its workers, the module or the consolidation have ended" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addTestClasses(classes("samples.StackSuite"))
        consolidation.state.coreTest.testClassesNotRun shouldBe empty
      }
      "list none of them as not run if it ended as not run itself" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addTestClasses(classes("samples.StackSuite"))
        module.endAsNotRun()
        consolidation.end()
        consolidation.state.coreTest.testClassesNotRun shouldBe empty
      }
      "have no failure for an unreadable assignment if it ended as not run" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addTestClasses(classes("samples.StackSuite"))
        module.addUnreadableAssignment("claim.log is locked")
        module.endAsNotRun()
        consolidation.state.coreTest.attachments.failures shouldBe empty
      }
      "list none of them as not run if it ended as not run itself after its workers had ended" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addTestClasses(classes("samples.StackSuite"))
        module.workersEnded(halted = true)
        module.endAsNotRun()
        consolidation.state.coreTest.testClassesNotRun shouldBe empty
      }
    }

    "its workers have ended" should {
      def endedWorkers(): ModuleResultStateBuilder = {
        val module = started().module(core)
        module.workersEnded(halted = false)
        module
      }
      for (
        (change, make) <- Vector[(String, ModuleResultStateBuilder => Unit)](
          "planned test classes are added" -> (_.addTestClasses(classes("samples.StackSuite"))),
          "the test classes assigned to a worker without a run are added" -> (_.addAssignedWithoutRun(classes("samples.StackSuite"))),
          "an unreadable assignment is added" -> (_.addUnreadableAssignment("claim.log is locked")),
          "a run is added" -> (_.addRun(None)),
          "its workers are recorded as ended again" -> (_.workersEnded(halted = false))
        )
      ) {
        s"throw an exception if $change" in {
          val module = endedWorkers()
          an[IllegalStateException] should be thrownBy make(module)
        }
      }
      "list a test class as could not start if it was added as assigned to a worker without a run" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addTestClasses(classes("samples.StackSuite"))
        module.addAssignedWithoutRun(classes("samples.StackSuite"))
        module.workersEnded(halted = true)
        consolidation.state.coreTest.testClassesNotRun shouldBe classes("samples.StackSuite").map(TestClassNotRun(_, NotRunReason.CouldNotStart))
      }
      "list as run stopped only the test class that a stopped run neither started on nor reported" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addTestClasses(
          classes("samples.CalculatorSuite", "samples.LedgerSuite", "samples.QueueSuite", "samples.StackSuite")
        )
        addEndedRunOfCore(consolidation, assigned = classes("samples.CalculatorSuite", "samples.LedgerSuite", "samples.StackSuite"))(
          calculatorStructure,
          """test class "samples.LedgerSuite" starting""",
          "run: RunStopped"
        )
        addEndedRunOfCore(consolidation, assigned = classes("samples.QueueSuite"))(runCompletes)
        module.workersEnded(halted = false)
        consolidation.state.coreTest.testClassesNotRun shouldBe classes("samples.StackSuite").map(TestClassNotRun(_, NotRunReason.RunStopped))
      }
      "list as halt on failure each test class that its run recorded as not run" in {
        val consolidation = started()
        val module = consolidation.module(core)
        val testClasses = classes("samples.QueueSuite", "samples.StackSuite")
        module.addTestClasses(testClasses)
        addEndedRunOfCore(consolidation, assigned = testClasses)(
          """|run halted on failure
             |test class "samples.QueueSuite" not run
             |test class "samples.StackSuite" not run
             |run: RunStopped"""
        )
        module.workersEnded(halted = true)
        consolidation.state.coreTest.testClassesNotRun shouldBe testClasses.map(TestClassNotRun(_, NotRunReason.HaltOnFailure))
      }
      "list a test class as could not start if its run reported that it completed, but its worker did not write its result" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addTestClasses(classes("samples.StackSuite"))
        addEndedRunOfCore(consolidation, assigned = classes("samples.StackSuite"), workerWroteResult = false)(runCompletes)
        module.workersEnded(halted = false)
        consolidation.state.coreTest.testClassesNotRun shouldBe classes("samples.StackSuite").map(TestClassNotRun(_, NotRunReason.CouldNotStart))
      }
      "attach a failure if a test class cannot be accounted for, and not before" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addTestClasses(classes("samples.StackSuite"))
        module.addUnreadableAssignment("claim.log is locked")
        val failuresBefore = consolidation.state.coreTest.attachments.failures
        module.workersEnded(halted = false)
        (failuresBefore, consolidation.state.coreTest.attachments.failures) shouldBe
          ((Vector.empty, Vector("Could not find out which test classes did not run: samples.StackSuite\nclaim.log is locked")))
      }
      "throw an exception if it is ended as not run and a test class cannot be accounted for" in {
        val module = started().module(core)
        module.addTestClasses(classes("samples.StackSuite"))
        module.addUnreadableAssignment("claim.log is locked")
        module.workersEnded(halted = true)
        an[IllegalStateException] should be thrownBy module.endAsNotRun()
      }
      "keep the failure for an unreadable assignment last if another failure is added later" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addTestClasses(classes("samples.StackSuite"))
        module.addUnreadableAssignment("claim.log is locked")
        module.workersEnded(halted = false)
        module.addFailure("the output of core.test could not be read")
        consolidation.state.coreTest.attachments.failures shouldBe
          Vector("the output of core.test could not be read", "Could not find out which test classes did not run: samples.StackSuite\nclaim.log is locked")
      }
      "list a test class as halt on failure after the module ends, if the build tool had halted when the workers ended" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addTestClasses(classes("samples.StackSuite"))
        module.workersEnded(halted = true)
        module.end()
        consolidation.state.coreTest.testClassesNotRun.map(_.reason) shouldBe Vector(NotRunReason.HaltOnFailure)
      }
    }

    "one of its runs has not ended" should {
      "throw an exception if its workers are recorded as ended" in {
        val module = started().module(core)
        module.addRun(None)
        an[IllegalStateException] should be thrownBy module.workersEnded(halted = false)
      }
      "still accept planned test classes if its workers are recorded as ended too early" in {
        val module = started().module(core)
        module.addRun(None)
        an[IllegalStateException] should be thrownBy module.workersEnded(halted = false)
        noException should be thrownBy module.addTestClasses(classes("samples.StackSuite"))
      }
    }

    "its workers are not recorded as ended" should {
      for (
        (moment, end) <- Vector[(String, (ConsolidatedTestResultStateBuilder, ModuleResultStateBuilder) => Unit)](
          "the module ends" -> ((_, module) => module.end()),
          "the consolidation ends" -> ((consolidation, _) => consolidation.end())
        )
      ) {
        s"list as could not start a test class whose run had not ended when $moment, whatever the run reported" in {
          val consolidation = started()
          val module = consolidation.module(core)
          module.addTestClasses(classes("samples.StackSuite"))
          val run = runOfCoreGiven(consolidation, runCompletes)
          run.addAssigned(classes("samples.StackSuite"))
          run.workerEnded(resultWithoutEntries)
          end(consolidation, module)
          consolidation.state.coreTest.testClassesNotRun shouldBe classes("samples.StackSuite").map(TestClassNotRun(_, NotRunReason.CouldNotStart))
        }
      }
      "list its planned test classes as could not start if it failed to start" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addTestClasses(classes("samples.StackSuite"))
        module.failedToStart("two fork groups share a folder")
        consolidation.state.coreTest.testClassesNotRun shouldBe classes("samples.StackSuite").map(TestClassNotRun(_, NotRunReason.CouldNotStart))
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
      "throw an exception if it is started" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.start()
      }
      "throw an exception if it is ended" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.end()
      }
      "throw an exception if it is recorded as failed to start" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.failedToStart("the check on core.test failed")
      }
      "throw an exception if it is recorded as having no tests matched" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.noTestsMatched()
      }
      "throw an exception if it is ended as not run" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.endAsNotRun()
      }
      "throw an exception if planned test classes are added" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.addTestClasses(classes("samples.StackSuite"))
      }
      "throw an exception if a run is added" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.addRun(None)
      }
      "throw an exception if a line is added" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        an[IllegalStateException] should be thrownBy module.add(stdout("late"))
      }
      "throw an exception if a failure is added" in {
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
      "throw an exception if it is ended as not run" in {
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
      "be aborted with cause failure attached if a failure is attached" in {
        val consolidation = started()
        consolidation.module(core).addFailure("the tests of core.test did not start")
        consolidation.state.coreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.FailureAttached))
      }
      "have failed if a failure is attached" in {
        val consolidation = started()
        consolidation.module(core).addFailure("the tests of core.test did not start")
        consolidation.state.coreTest.failed shouldBe true
      }
      "be aborted with cause not ended if the consolidation ended before it" in {
        val consolidation = started()
        consolidation.module(core)
        consolidation.end()
        consolidation.state.coreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NotEnded))
      }
      "be aborted with cause not ended if the consolidation ended before it, whatever failure is attached" in {
        val consolidation = started()
        consolidation.module(core).addFailure("the tests of core.test did not start")
        consolidation.end()
        consolidation.state.coreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NotEnded))
      }
      "be aborted with cause failure attached if a failure is attached and no tests matched" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.noTestsMatched()
        module.addFailure("the output of core.test could not be read")
        consolidation.state.coreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.FailureAttached))
      }
      "be aborted with cause not ended if the consolidation ended before it and no tests matched" in {
        val consolidation = started()
        consolidation.module(core).noTestsMatched()
        consolidation.end()
        consolidation.state.coreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NotEnded))
      }
      "be not run if it ended as not run and no tests matched" in {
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
      "have no outcome if it ended before the consolidation with no failure attached" in {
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
      "renumber an earlier run if a run added later comes before it" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.addRun(Some(workerAt(0, 1))).add(stdout("added first"))
        val earlier = consolidation.state
        module.addRun(Some(workerAt(0, 0)))
        val renumbered = consolidation.state.coreTest.runs.find(_.output.nonEmpty).map(_.number.value)
        (earlier.onlyRunOfCoreTest.number.value, renumbered) shouldBe ((1, Some(2)))
      }
    }

    "its state has been read" should {
      "give the same state after a write to another module" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure)
        val earlier = consolidation.state.coreTest
        consolidation.module(api).start()
        consolidation.state.coreTest should be theSameInstanceAs earlier
      }

      for (
        (write, make) <- Vector[(String, ModuleResultStateBuilder => Unit)](
          "it starts" -> (_.start()),
          "it ends" -> (_.end()),
          "it fails to start" -> (_.failedToStart("the check on core.test failed")),
          "it ends as not run" -> (_.endAsNotRun()),
          "planned test classes are added" -> (_.addTestClasses(classes("samples.QueueSuite"))),
          "its workers are recorded as ended" -> (_.workersEnded(halted = false)),
          "it is recorded as having no tests matched" -> (_.noTestsMatched()),
          "a run is added" -> (_.addRun(None)),
          "a line is added" -> (_.add(stdout("discovering"))),
          "a failure is added" -> (_.addFailure("the output of core.test could not be read"))
        )
      ) {
        s"give a new state after $write" in {
          assertNewStateAfter(make)(coreWithPlannedTestClass)
        }
      }
      for (
        (write, make) <- Vector[(String, RunResultStateBuilder => Unit)](
          "an event is added to one of its runs" -> (run => runEventsOf(calculatorStructure).foreach(run.add)),
          "a line is added to one of its runs" -> (_.add(stdout("captured"))),
          "a failure is added to one of its runs" -> (_.addFailure("the event log could not be read")),
          "assigned test classes are added to one of its runs" -> (_.addAssigned(classes("samples.CalculatorSuite"))),
          "one of its runs ends" -> (_.end())
        )
      ) {
        s"give a new state after $write" in {
          assertNewStateAfter(make)(coreWithPlannedTestClass(_).addRun(None))
        }
      }
      "give a new state after the consolidation ends" in {
        assertNewStateAfter[ConsolidatedTestResultStateBuilder](_.end()) { consolidation =>
          coreWithPlannedTestClass(consolidation)
          consolidation
        }
      }
    }
  }
}
